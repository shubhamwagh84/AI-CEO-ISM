package com.aiceo.ism.scan;

import java.util.Comparator;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.stocks.Stock;

@Service
public class DynamicIntradayUniverseService {
    private static final int MIN_SCAN_UNIVERSE_SIZE = 20;

    private final OfficialNiftyUniverseService officialNiftyUniverseService;
    private final MarketDataProvider marketDataProvider;
    private final boolean enabled;
    private final int poolSize;

    public DynamicIntradayUniverseService(
            OfficialNiftyUniverseService officialNiftyUniverseService,
            MarketDataProvider marketDataProvider,
            @Value("${app.dynamic-universe.enabled:true}") boolean enabled,
            @Value("${app.dynamic-universe.pool-size:100}") int poolSize
    ) {
        this.officialNiftyUniverseService = officialNiftyUniverseService;
        this.marketDataProvider = marketDataProvider;
        this.enabled = enabled;
        this.poolSize = Math.max(MIN_SCAN_UNIVERSE_SIZE, poolSize);
    }

    public DynamicUniverseResult select(int requestedLimit) {
        return select(requestedLimit, requestedLimit);
    }

    public DynamicUniverseResult select(int requestedLimit, int fullAnalysisLimit) {
        int requestedScanSize = Math.max(MIN_SCAN_UNIVERSE_SIZE, requestedLimit);
        int requestedFullAnalysisSize = Math.max(1, Math.min(requestedScanSize, fullAnalysisLimit));
        OfficialNiftyUniverseResult officialUniverse = officialNiftyUniverseService.select(requestedScanSize);
        List<Stock> pool = officialUniverse.stocks();
        if (!enabled || pool.size() <= requestedFullAnalysisSize) {
            List<Stock> fallback = pool.stream().limit(requestedFullAnalysisSize).toList();
            return new DynamicUniverseResult(
                    fallback,
                    pool.size(),
                    0,
                    requestedScanSize,
                    requestedFullAnalysisSize,
                    false,
                    officialUniverse.summary()
                            + " Dynamic Universe Agent used official index order because dynamic scoring was disabled or the pool was too small.",
                    List.of()
            );
        }

        List<DynamicUniverseCandidate> scored;
        marketDataProvider.prepareIntradayScan(pool);
        try {
            scored = pool.stream()
                    .map(this::score)
                    .flatMap(List::stream)
                    .sorted(Comparator.comparingDouble(DynamicUniverseCandidate::score).reversed())
                    .toList();
        } finally {
            marketDataProvider.finishIntradayScan();
        }

        if (scored.isEmpty()) {
            List<Stock> fallback = pool.stream().limit(requestedFullAnalysisSize).toList();
            return new DynamicUniverseResult(
                    fallback,
                    pool.size(),
                    0,
                    requestedScanSize,
                    requestedFullAnalysisSize,
                    false,
                    officialUniverse.summary()
                            + " Dynamic Universe Agent could not score live candidates, so the scan used official index order.",
                    List.of()
            );
        }

        List<DynamicUniverseCandidate> selected = scored.stream()
                .limit(requestedFullAnalysisSize)
                .toList();
        List<Stock> stocks = selected.stream()
                .map(DynamicUniverseCandidate::stock)
                .toList();
        String summary = officialUniverse.summary()
                + " Dynamic Universe Agent scored " + scored.size()
                + " live stocks from the " + officialUniverse.indexName() + " pool of " + pool.size()
                + " and selected " + stocks.size()
                + " highest-activity names for full agent analysis from the requested "
                + requestedScanSize + " stock universe.";
        return new DynamicUniverseResult(
                stocks,
                pool.size(),
                scored.size(),
                requestedScanSize,
                requestedFullAnalysisSize,
                true,
                summary,
                selected.stream().limit(5).toList()
        );
    }

    private List<DynamicUniverseCandidate> score(Stock stock) {
        try {
            IntradaySnapshot snapshot = marketDataProvider.fastIntradaySnapshot(stock);
            double movePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
            double rangePercent = percent(snapshot.high() - snapshot.low(), snapshot.currentPrice());
            double score = score(snapshot, movePercent, rangePercent);
            return List.of(new DynamicUniverseCandidate(
                    stock,
                    snapshot,
                    round(score),
                    round(movePercent),
                    round(rangePercent),
                    reason(snapshot, movePercent, rangePercent)
            ));
        } catch (RuntimeException exception) {
            return List.of();
        }
    }

    private double score(IntradaySnapshot snapshot, double movePercent, double rangePercent) {
        double relativeVolumeScore = Math.min(40, Math.max(0, snapshot.relativeVolume()) * 12);
        double moveScore = Math.min(25, Math.abs(movePercent) * 8);
        double rangeScore = Math.min(15, rangePercent * 4);
        double trendScore = 0;
        if (snapshot.currentPrice() > snapshot.vwap()) {
            trendScore += 7;
        }
        if (snapshot.ema9() > snapshot.ema20()) {
            trendScore += 6;
        }
        if (snapshot.currentPrice() > snapshot.previousClose()) {
            trendScore += 4;
        }
        double liquidityScore = Math.min(10, Math.log10(Math.max(10, snapshot.volume())) * 2);
        return relativeVolumeScore + moveScore + rangeScore + trendScore + liquidityScore;
    }

    private String reason(IntradaySnapshot snapshot, double movePercent, double rangePercent) {
        return "Dynamic universe score from relative volume "
                + round(snapshot.relativeVolume())
                + "x, price move "
                + round(movePercent)
                + "%, intraday range "
                + round(rangePercent)
                + "%, price "
                + (snapshot.currentPrice() >= snapshot.vwap() ? "above" : "below")
                + " VWAP.";
    }

    private double percent(double numerator, double denominator) {
        if (denominator == 0) {
            return 0;
        }
        return numerator / denominator * 100;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
