package com.aiceo.ism.scan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.stocks.Stock;

@Service
public class DynamicIntradayUniverseService {
    private static final int MIN_SCAN_UNIVERSE_SIZE = 20;

    private static final MarketContext NEUTRAL_CONTEXT = new MarketContext(
            "Neutral", "Medium", "Buy", 0, 0, 0, "", 0, 0, 0,
            List.of(), List.of(), "unavailable", java.time.OffsetDateTime.now());

    private final OfficialNiftyUniverseService officialNiftyUniverseService;
    private final MarketDataProvider marketDataProvider;
    private final boolean enabled;
    private final int poolSize;
    private final double biasSkewRatio;

    public DynamicIntradayUniverseService(
            OfficialNiftyUniverseService officialNiftyUniverseService,
            MarketDataProvider marketDataProvider,
            @Value("${app.dynamic-universe.enabled:true}") boolean enabled,
            @Value("${app.dynamic-universe.pool-size:100}") int poolSize,
            @Value("${app.dynamic-universe.bias-skew-ratio:0.65}") double biasSkewRatio
    ) {
        this.officialNiftyUniverseService = officialNiftyUniverseService;
        this.marketDataProvider = marketDataProvider;
        this.enabled = enabled;
        this.poolSize = Math.max(MIN_SCAN_UNIVERSE_SIZE, poolSize);
        this.biasSkewRatio = Math.min(0.9, Math.max(0.5, biasSkewRatio));
    }

    public DynamicUniverseResult select(int requestedLimit) {
        return select(requestedLimit, requestedLimit);
    }

    public DynamicUniverseResult select(int requestedLimit, int fullAnalysisLimit) {
        int requestedScanSize = Math.max(MIN_SCAN_UNIVERSE_SIZE, requestedLimit);
        int requestedFullAnalysisSize = Math.max(1, Math.min(requestedScanSize, fullAnalysisLimit));
        OfficialNiftyUniverseResult officialUniverse = officialNiftyUniverseService.select(requestedScanSize);
        List<Stock> pool = officialUniverse.stocks();
        return selectFromPool(
                pool,
                requestedScanSize,
                requestedFullAnalysisSize,
                officialUniverse.indexName(),
                officialUniverse.summary(),
                NEUTRAL_CONTEXT
        );
    }

    public DynamicUniverseResult selectFromPool(
            List<Stock> pool,
            int requestedScanSize,
            int fullAnalysisLimit,
            String universeName,
            String sourceSummary,
            MarketContext marketContext
    ) {
        int normalizedScanSize = Math.max(MIN_SCAN_UNIVERSE_SIZE, requestedScanSize);
        int requestedFullAnalysisSize = Math.max(1, Math.min(Math.max(1, pool == null ? 0 : pool.size()), fullAnalysisLimit));
        List<Stock> scanPool = pool == null ? List.of() : pool;
        String summaryPrefix = sourceSummary == null || sourceSummary.isBlank()
                ? "Merged scan universe loaded " + scanPool.size() + " stock(s)."
                : sourceSummary;
        if (!enabled || scanPool.size() <= requestedFullAnalysisSize) {
            List<Stock> fallback = scanPool.stream().limit(requestedFullAnalysisSize).toList();
            return new DynamicUniverseResult(
                    fallback,
                    scanPool.size(),
                    0,
                    normalizedScanSize,
                    requestedFullAnalysisSize,
                    false,
                    summaryPrefix
                            + " Dynamic Universe Agent used official index order because dynamic scoring was disabled or the pool was too small.",
                    List.of()
            );
        }

        List<DynamicUniverseCandidate> scored;
        marketDataProvider.prepareIntradayScan(scanPool);
        try {
            scored = scanPool.stream()
                    .map(this::score)
                    .flatMap(List::stream)
                    .sorted(Comparator.comparingDouble(DynamicUniverseCandidate::score).reversed())
                    .toList();
        } finally {
            marketDataProvider.finishIntradayScan();
        }

        if (scored.isEmpty()) {
            List<Stock> fallback = scanPool.stream().limit(requestedFullAnalysisSize).toList();
            return new DynamicUniverseResult(
                    fallback,
                    scanPool.size(),
                    0,
                    normalizedScanSize,
                    requestedFullAnalysisSize,
                    false,
                    summaryPrefix
                            + " Dynamic Universe Agent could not score live candidates, so the scan used official index order.",
                    List.of()
            );
        }

        List<DynamicUniverseCandidate> selected = balancedSelection(scored, requestedFullAnalysisSize, marketContext);
        List<Stock> stocks = selected.stream()
                .map(DynamicUniverseCandidate::stock)
                .toList();
        String summary = summaryPrefix
                + " Dynamic Universe Agent scored " + scored.size()
                + " live stocks from the " + (universeName == null || universeName.isBlank() ? "merged universe" : universeName)
                + " pool of " + scanPool.size()
                + " and selected " + stocks.size()
                + " highest-activity names across BUY and SELL pressure for full agent analysis from the requested "
                + normalizedScanSize + " stock universe.";
        return new DynamicUniverseResult(
                stocks,
                scanPool.size(),
                scored.size(),
                normalizedScanSize,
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
            double buyScore = directionalScore(snapshot, movePercent, rangePercent, "BUY");
            double sellScore = directionalScore(snapshot, movePercent, rangePercent, "SELL");
            double score = Math.max(buyScore, sellScore);
            String preferredAction = buyScore >= sellScore ? "BUY" : "SELL";
            return List.of(new DynamicUniverseCandidate(
                    stock,
                    snapshot,
                    round(score),
                    preferredAction,
                    round(buyScore),
                    round(sellScore),
                    round(movePercent),
                    round(rangePercent),
                    reason(snapshot, movePercent, rangePercent, preferredAction, buyScore, sellScore)
            ));
        } catch (RuntimeException exception) {
            return List.of();
        }
    }

    private List<DynamicUniverseCandidate> balancedSelection(
            List<DynamicUniverseCandidate> scored,
            int requestedFullAnalysisSize,
            MarketContext marketContext
    ) {
        Map<String, DynamicUniverseCandidate> selected = new LinkedHashMap<>();
        QuotaSplit split = quotaSplit(requestedFullAnalysisSize, marketContext);
        addBySide(selected, scored, "BUY", split.buyQuota(), requestedFullAnalysisSize);
        addBySide(selected, scored, "SELL", split.sellQuota(), requestedFullAnalysisSize);
        for (DynamicUniverseCandidate candidate : scored) {
            if (selected.size() >= requestedFullAnalysisSize) {
                break;
            }
            selected.putIfAbsent(candidate.stock().exchange() + ":" + candidate.stock().symbol(), candidate);
        }
        return new ArrayList<>(selected.values());
    }

    QuotaSplit quotaSplit(int requestedFullAnalysisSize, MarketContext marketContext) {
        String bias = marketContext == null || marketContext.marketBias() == null
                ? ""
                : marketContext.marketBias().trim();
        if ("Bullish".equalsIgnoreCase(bias)) {
            int buyQuota = Math.max(1, (int) Math.round(requestedFullAnalysisSize * biasSkewRatio));
            int sellQuota = Math.max(1, requestedFullAnalysisSize - buyQuota);
            return new QuotaSplit(buyQuota, sellQuota);
        }
        if ("Bearish".equalsIgnoreCase(bias)) {
            int sellQuota = Math.max(1, (int) Math.round(requestedFullAnalysisSize * biasSkewRatio));
            int buyQuota = Math.max(1, requestedFullAnalysisSize - sellQuota);
            return new QuotaSplit(buyQuota, sellQuota);
        }
        int evenQuota = Math.max(1, requestedFullAnalysisSize / 2);
        return new QuotaSplit(evenQuota, evenQuota);
    }

    record QuotaSplit(int buyQuota, int sellQuota) {
    }

    private void addBySide(
            Map<String, DynamicUniverseCandidate> selected,
            List<DynamicUniverseCandidate> scored,
            String side,
            int quota,
            int maxSize
    ) {
        scored.stream()
                .filter(candidate -> side.equals(candidate.preferredAction()))
                .limit(quota)
                .forEach(candidate -> {
                    if (selected.size() < maxSize) {
                        selected.putIfAbsent(candidate.stock().exchange() + ":" + candidate.stock().symbol(), candidate);
                    }
                });
    }

    double directionalScore(IntradaySnapshot snapshot, double movePercent, double rangePercent, String side) {
        double priceVolumeConfirmationScore = priceVolumeConfirmationScore(snapshot.relativeVolume(), movePercent);
        double directionTrendScore = directionTrendScore(snapshot, movePercent, side);
        double relativeVolumeScore = relativeVolumeScore(snapshot.relativeVolume());
        double vwapDistanceScore = vwapDistanceScore(snapshot, side);
        double liquidityScore = liquidityScore(snapshot.volume());
        double rangePenalty = rangePenalty(rangePercent);
        return priceVolumeConfirmationScore
                + directionTrendScore
                + relativeVolumeScore
                + vwapDistanceScore
                + liquidityScore
                - rangePenalty;
    }

    private double priceVolumeConfirmationScore(double relativeVolume, double movePercent) {
        double rawConfirmation = Math.max(0, relativeVolume) * Math.abs(movePercent);
        if (rawConfirmation >= 6.0) {
            return 35;
        }
        if (rawConfirmation >= 4.0) {
            return 28;
        }
        if (rawConfirmation >= 2.5) {
            return 20;
        }
        if (rawConfirmation >= 1.5) {
            return 13;
        }
        if (rawConfirmation >= 0.8) {
            return 7;
        }
        return 2;
    }

    private double directionTrendScore(IntradaySnapshot snapshot, double movePercent, String side) {
        double score = 0;
        if ("BUY".equals(side)) {
            if (snapshot.currentPrice() > snapshot.vwap()) {
                score += 10;
            }
            if (snapshot.ema9() > snapshot.ema20()) {
                score += 10;
            }
            if (movePercent >= 0.5) {
                score += 5;
            }
            if (snapshot.currentPrice() > snapshot.ema9()) {
                score += 5;
            }
        } else {
            if (snapshot.currentPrice() < snapshot.vwap()) {
                score += 10;
            }
            if (snapshot.ema9() < snapshot.ema20()) {
                score += 10;
            }
            if (movePercent <= -0.5) {
                score += 5;
            }
            if (snapshot.currentPrice() < snapshot.ema9()) {
                score += 5;
            }
        }
        return score;
    }

    private double relativeVolumeScore(double relativeVolume) {
        if (relativeVolume >= 3.0) {
            return 20;
        }
        if (relativeVolume >= 2.0) {
            return 15;
        }
        if (relativeVolume >= 1.5) {
            return 10;
        }
        if (relativeVolume >= 1.2) {
            return 6;
        }
        return 2;
    }

    private double vwapDistanceScore(IntradaySnapshot snapshot, String side) {
        double vwap = snapshot.vwap();
        if (vwap == 0) {
            return 0;
        }
        double distancePercent = "BUY".equals(side)
                ? percent(snapshot.currentPrice() - vwap, vwap)
                : percent(vwap - snapshot.currentPrice(), vwap);
        if (distancePercent >= 1.5) {
            return 10;
        }
        if (distancePercent >= 0.8) {
            return 7;
        }
        if (distancePercent >= 0.3) {
            return 4;
        }
        if (distancePercent >= 0.0) {
            return 1;
        }
        return 0;
    }

    private double liquidityScore(long volume) {
        if (volume >= 1_000_000) {
            return 10;
        }
        if (volume >= 500_000) {
            return 8;
        }
        if (volume >= 200_000) {
            return 6;
        }
        if (volume >= 75_000) {
            return 4;
        }
        return 1;
    }

    private double rangePenalty(double rangePercent) {
        if (rangePercent > 6.0) {
            return 8;
        }
        if (rangePercent > 5.0) {
            return 5;
        }
        if (rangePercent > 4.0) {
            return 2;
        }
        return 0;
    }

    private String reason(IntradaySnapshot snapshot, double movePercent, double rangePercent, String preferredAction, double buyScore, double sellScore) {
        return "Direction-aware Dynamic Universe score prefers " + preferredAction
                + " from BUY score " + round(buyScore)
                + ", SELL score " + round(sellScore)
                + ", using price-volume confirmation, trend, VWAP distance, liquidity, and range penalty. Relative volume "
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
