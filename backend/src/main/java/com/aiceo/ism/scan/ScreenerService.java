package com.aiceo.ism.scan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.stocks.Stock;

@Service
public class ScreenerService {
    private final ScanService scanService;
    private final MarketDataProvider marketDataProvider;
    private final int maxIndicatorFetchCount;
    private final int parallelism;

    public ScreenerService(
            ScanService scanService,
            MarketDataProvider marketDataProvider,
            @Value("${app.screener.max-indicator-fetch-count:200}") int maxIndicatorFetchCount,
            @Value("${app.screener.parallelism:4}") int parallelism
    ) {
        this.scanService = scanService;
        this.marketDataProvider = marketDataProvider;
        this.maxIndicatorFetchCount = Math.max(1, maxIndicatorFetchCount);
        this.parallelism = Math.max(1, Math.min(8, parallelism));
    }

    public ScreenerResult find(ScanRequest request) {
        return find(request, progress -> {
        });
    }

    public ScreenerResult find(ScanRequest request, Consumer<ScanProgressUpdate> progressConsumer) {
        Consumer<ScanProgressUpdate> progress = progressConsumer == null ? update -> {
        } : progressConsumer;
        ScanRequest scanRequest = request == null ? new ScanRequest(null, null) : request;
        progress.accept(new ScanProgressUpdate(5, "Resolving selected stock universe."));
        List<Stock> pool = scanRequest.hasCustomSymbols()
                ? scanService.resolveCustomStocks(scanRequest.normalizedSymbols())
                : scanService.buildMergedUniverse(scanRequest, scanService.scanUniverseLimit(0, scanRequest)).stocks();

        int universeSize = pool.size();
        List<Stock> capped = pool.stream().limit(maxIndicatorFetchCount).toList();
        progress.accept(new ScanProgressUpdate(10, "Preparing Zerodha quote batch for " + capped.size() + " stock(s)."));

        List<ScreenerRow> rows;
        int analyzedCount;
        int matchedCount;
        marketDataProvider.prepareIntradayScan(capped);
        try {
            List<IntradayResult> results = fetchInParallel(capped, progress);
            progress.accept(new ScanProgressUpdate(90, "Sorting analyzed stocks by current price gap from EMA9."));
            analyzedCount = (int) results.stream().filter(IntradayResult::succeeded).count();
            rows = results.stream()
                    .filter(IntradayResult::succeeded)
                    .map(this::toRow)
                    .sorted(Comparator.comparingDouble((ScreenerRow row) -> Math.abs(row.ema9Gap())).reversed()
                            .thenComparing(Comparator.comparingDouble((ScreenerRow row) -> Math.abs(row.ema20Gap())).reversed())
                            .thenComparing(ScreenerRow::symbol))
                    .toList();
            matchedCount = rows.size();
        } finally {
            marketDataProvider.finishIntradayScan();
        }

        progress.accept(new ScanProgressUpdate(100, "Stock Finder completed."));
        String summary = "Analyzed " + analyzedCount + " of " + universeSize
                + " merged universe stock(s) (capped at " + maxIndicatorFetchCount + "); "
                + matchedCount + " live indicator row(s) returned, sorted by strongest current price gap from EMA9.";
        return new ScreenerResult(rows, universeSize, analyzedCount, matchedCount, maxIndicatorFetchCount, summary);
    }

    private List<IntradayResult> fetchInParallel(List<Stock> stocks, Consumer<ScanProgressUpdate> progress) {
        if (stocks.isEmpty()) {
            return List.of();
        }
        int workers = Math.max(1, Math.min(parallelism, stocks.size()));
        ExecutorService executor = Executors.newFixedThreadPool(workers, screenerThreadFactory());
        CompletionService<IntradayResult> completionService = new ExecutorCompletionService<>(executor);
        for (Stock stock : stocks) {
            completionService.submit(fetchTask(stock));
        }
        List<IntradayResult> results = new ArrayList<>();
        try {
            for (int index = 0; index < stocks.size(); index++) {
                Future<IntradayResult> future = completionService.take();
                results.add(future.get());
                int completed = index + 1;
                int percent = 10 + (int) Math.round((completed / (double) stocks.size()) * 78);
                progress.accept(new ScanProgressUpdate(
                        percent,
                        "Fetched Zerodha indicators for " + completed + " of " + stocks.size() + " stock(s)."
                ));
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Screener indicator fetch was interrupted.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Screener indicator fetch failed.", exception);
        } finally {
            executor.shutdownNow();
        }
        return results;
    }

    private Callable<IntradayResult> fetchTask(Stock stock) {
        return () -> {
            try {
                return new IntradayResult(stock, marketDataProvider.intradaySnapshot(stock), true);
            } catch (RuntimeException exception) {
                return new IntradayResult(stock, null, false);
            }
        };
    }

    private ThreadFactory screenerThreadFactory() {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, "screener-fetch-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    private ScreenerRow toRow(IntradayResult result) {
        IntradaySnapshot snapshot = result.snapshot();
        Stock stock = result.stock();
        double ema9Gap = snapshot.currentPrice() - snapshot.ema9();
        double ema9GapPercent = snapshot.ema9() <= 0 ? 0 : ema9Gap / snapshot.ema9() * 100;
        double ema20Gap = snapshot.currentPrice() - snapshot.ema20();
        double ema20GapPercent = snapshot.ema20() <= 0 ? 0 : ema20Gap / snapshot.ema20() * 100;
        return new ScreenerRow(
                stock.symbol(),
                stock.companyName(),
                stock.sector(),
                stock.exchange(),
                snapshot.currentPrice(),
                snapshot.previousClose(),
                snapshot.open(),
                snapshot.high(),
                snapshot.low(),
                snapshot.vwap(),
                snapshot.ema9(),
                snapshot.ema20(),
                round(ema9Gap),
                round(ema9GapPercent),
                round(ema20Gap),
                round(ema20GapPercent),
                snapshot.rsi(),
                snapshot.volume(),
                snapshot.relativeVolume()
        );
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record IntradayResult(Stock stock, IntradaySnapshot snapshot, boolean succeeded) {
    }
}
