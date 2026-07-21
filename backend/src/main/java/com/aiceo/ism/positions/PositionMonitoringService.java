package com.aiceo.ism.positions;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.agents.MarketContextAgent;
import com.aiceo.ism.agents.IntradayAgentContext;
import com.aiceo.ism.agents.RiskManagementAgent;
import com.aiceo.ism.agents.TechnicalAnalysisAgent;
import com.aiceo.ism.agents.VolumeLiquidityAgent;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.BullishProbabilityCalculator;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.DelegatingMarketDataProvider;
import com.aiceo.ism.market.TechnicalSignalCalculator;
import com.aiceo.ism.market.VolumeSignalCalculator;
import com.aiceo.ism.market.ZerodhaHistoricalCandleService;
import com.aiceo.ism.market.ZerodhaQuoteResponse;
import com.aiceo.ism.market.ZerodhaQuoteService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StockCandle;
import com.aiceo.ism.stocks.StockCandlesResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class PositionMonitoringService {
    private static final String OPEN = "OPEN";
    private static final String CLOSED = "CLOSED";
    private static final String HOLD = "HOLD";
    private static final String BOOK_PROFIT = "BOOK_PROFIT";
    private static final String TRAIL_STOP = "TRAIL_STOP";
    private static final String EXIT = "EXIT";
    private static final String CUT_LOSS = "CUT_LOSS";

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final MarketDataProvider marketDataProvider;
    private final DelegatingMarketDataProvider delegatingMarketDataProvider;
    private final MarketContextAgent marketContextAgent;
    private final VolumeLiquidityAgent volumeLiquidityAgent;
    private final TechnicalAnalysisAgent technicalAnalysisAgent;
    private final RiskManagementAgent riskManagementAgent;
    private final ZerodhaQuoteService zerodhaQuoteService;
    private final ZerodhaHistoricalCandleService zerodhaHistoricalCandleService;
    private final int reviewParallelism;
    private final double manualEntryMaxLivePriceDriftPercent;
    private final Duration reviewDelay;

    public PositionMonitoringService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            MarketDataProvider marketDataProvider,
            DelegatingMarketDataProvider delegatingMarketDataProvider,
            MarketContextAgent marketContextAgent,
            VolumeLiquidityAgent volumeLiquidityAgent,
            TechnicalAnalysisAgent technicalAnalysisAgent,
            RiskManagementAgent riskManagementAgent,
            ZerodhaQuoteService zerodhaQuoteService,
            ZerodhaHistoricalCandleService zerodhaHistoricalCandleService,
            @Value("${app.positions.review-parallelism:3}") int reviewParallelism,
            @Value("${app.positions.review-fixed-delay-ms:50000}") long reviewFixedDelayMs,
            @Value("${app.positions.manual-entry.max-live-price-drift-percent:2.0}") double manualEntryMaxLivePriceDriftPercent
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.marketDataProvider = marketDataProvider;
        this.delegatingMarketDataProvider = delegatingMarketDataProvider;
        this.marketContextAgent = marketContextAgent;
        this.volumeLiquidityAgent = volumeLiquidityAgent;
        this.technicalAnalysisAgent = technicalAnalysisAgent;
        this.riskManagementAgent = riskManagementAgent;
        this.zerodhaQuoteService = zerodhaQuoteService;
        this.zerodhaHistoricalCandleService = zerodhaHistoricalCandleService;
        this.reviewParallelism = Math.max(1, reviewParallelism);
        this.reviewDelay = Duration.ofMillis(Math.max(10000, reviewFixedDelayMs));
        this.manualEntryMaxLivePriceDriftPercent = Math.max(0.1, manualEntryMaxLivePriceDriftPercent);
    }

    @PostConstruct
    void ensureSchema() {
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS exchange VARCHAR(20) DEFAULT 'NSE'");
        jdbcTemplate.execute("UPDATE open_positions SET exchange = 'NSE' WHERE exchange IS NULL OR exchange = ''");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS last_error CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ALTER COLUMN scan_id SET NULL");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS bullish_probability_json CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS prev_snapshot_json CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS intraday_health_json CLOB");
    }

    public List<OpenPositionItem> list(String status) {
        if (status == null || status.isBlank() || "OPEN".equalsIgnoreCase(status)) {
            return jdbcTemplate.query("""
                    SELECT * FROM open_positions
                    WHERE status = ?
                    ORDER BY opened_at ASC, id ASC
                    """, (resultSet, rowNumber) -> map(resultSet), OPEN);
        }
        if ("ALL".equalsIgnoreCase(status)) {
            return jdbcTemplate.query("""
                    SELECT * FROM open_positions
                    ORDER BY opened_at ASC, id ASC
                    """, (resultSet, rowNumber) -> map(resultSet));
        }
        return jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ?
                ORDER BY opened_at ASC, id ASC
                """, (resultSet, rowNumber) -> map(resultSet), status.toUpperCase());
    }

    public OpenPositionItem open(OpenPositionRequest request) {
        OffsetDateTime now = OffsetDateTime.now();
        ManualEntryValidation manualValidation = validateManualEntry(request);
        double entryPrice = manualValidation.entryPrice();
        List<String> evidence = new ArrayList<>(List.of(
                request.scanIdOrNull() == null
                        ? "Position opened manually from the Positions page."
                        : "Position opened from CEO opportunity rank " + request.originRank(),
                "User executed side: " + request.side().toUpperCase(),
                "Entry price recorded at Rs " + round(entryPrice)
        ));
        if (manualValidation.livePrice() != null) {
            evidence.add("Live Zerodha quote at entry validation: Rs " + round(manualValidation.livePrice()));
            evidence.add("Entry price drift from live quote: " + round(manualValidation.driftPercent()) + "%");
        }
        List<String> warnings = new ArrayList<>(List.of("Position will be rechecked automatically about every " + reviewDelay.toSeconds() + " seconds while it remains open."));
        if (manualValidation.warning() != null && !manualValidation.warning().isBlank()) {
            warnings.add(manualValidation.warning());
        }
        String reviewEvidence = toJson(evidence);
        String reviewWarnings = toJson(warnings);
        double initialCurrentPrice = manualValidation.livePrice() == null ? entryPrice : manualValidation.livePrice();
        jdbcTemplate.update("""
                INSERT INTO open_positions (
                    scan_id, symbol, company_name, sector, exchange, side, status, quantity,
                    origin_action, origin_rank, origin_confidence,
                    entry_price, target1, target2, stop_loss,
                    current_price, pnl_percent,
                    suggestion_action, suggestion_strength, suggestion_summary,
                    review_evidence_json, review_warnings_json,
                    source_status, review_count, opened_at, last_reviewed_at, next_review_at,
                    closed_at, updated_at, last_error, intraday_health_json
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                request.scanIdOrNull(),
                request.symbol().toUpperCase(),
                request.companyName(),
                request.sector(),
                request.exchange(),
                request.side().toUpperCase(),
                OPEN,
                request.quantityOrDefault(),
                request.originAction().toUpperCase(),
                request.originRank(),
                request.originConfidence(),
                entryPrice,
                request.target1OrDefault(entryPrice),
                request.target2OrDefault(entryPrice),
                request.stopLossOrDefault(entryPrice),
                initialCurrentPrice,
                round(pnlPercent(request.side(), entryPrice, initialCurrentPrice)),
                HOLD,
                "Moderate",
                "Position opened. Awaiting first scheduled review.",
                reviewEvidence,
                reviewWarnings,
                manualValidation.livePrice() == null ? "quote-unavailable" : "live",
                0,
                now,
                null,
                nextReviewAt(now),
                null,
                now,
                null,
                null
        );
        return findBySymbol(request.symbol()).orElseThrow(() -> new IllegalStateException("Unable to create open position."));
    }

    private ManualEntryValidation validateManualEntry(OpenPositionRequest request) {
        if (request.scanIdOrNull() != null) {
            return new ManualEntryValidation(request.requiredEntryPrice(), null, 0, null);
        }
        ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(request.symbol(), request.exchange());
        if (!"success".equalsIgnoreCase(quote.status()) || quote.lastPrice() == null || quote.lastPrice() <= 0) {
            if (request.entryPrice() == null || request.entryPrice() <= 0) {
                throw new IllegalArgumentException("Entry price is blank and live Zerodha quote is unavailable, so the position cannot be opened safely.");
            }
            String message = quote.message() == null || quote.message().isBlank()
                    ? "Live Zerodha quote was unavailable at position creation."
                    : quote.message();
            return new ManualEntryValidation(
                    request.entryPrice(),
                    null,
                    0,
                    "Live quote unavailable during manual entry validation: " + message
            );
        }
        double livePrice = quote.lastPrice();
        double entryPrice = request.entryPrice() == null || request.entryPrice() <= 0 ? livePrice : request.entryPrice();
        double driftPercent = Math.abs(entryPrice - livePrice) / livePrice * 100;
        if (driftPercent > manualEntryMaxLivePriceDriftPercent) {
            throw new IllegalArgumentException(
                    "Entry price is too far from live Zerodha price. "
                            + request.exchange() + ":" + request.symbol().toUpperCase()
                            + " live price is Rs " + round(livePrice)
                            + ", entered price is Rs " + round(entryPrice)
                            + ", drift is " + round(driftPercent)
                            + "%. Maximum allowed drift is " + round(manualEntryMaxLivePriceDriftPercent) + "%."
            );
        }
        return new ManualEntryValidation(entryPrice, livePrice, driftPercent, null);
    }

    public OpenPositionItem close(long positionId) {
        OpenPositionItem item = find(positionId).orElseThrow(() -> new IllegalArgumentException("Position not found."));
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update("""
                UPDATE open_positions
                    SET status = ?, suggestion_action = ?, suggestion_strength = ?, suggestion_summary = ?,
                    review_evidence_json = ?, review_warnings_json = ?, closed_at = ?, next_review_at = NULL,
                    last_reviewed_at = ?, updated_at = ?, last_error = NULL
                WHERE id = ?
                """,
                CLOSED,
                "CLOSED",
                "Closed by user",
                "User closed this position from the Open Positions page.",
                toJson(List.of("User closed the position manually.")),
                toJson(List.of("Automatic review stopped because the position is now closed.")),
                now,
                    now,
                    now,
                    positionId
            );
        return find(positionId).orElse(item);
    }

    @Scheduled(fixedDelayString = "${app.positions.review-fixed-delay-ms:50000}")
    public void reviewDuePositions() {
        reviewDueNow();
    }

    public int reviewDueNow() {
        return reviewItems(jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ? AND next_review_at IS NOT NULL AND next_review_at <= ?
                ORDER BY next_review_at ASC, opened_at ASC
                LIMIT 100
                """, (resultSet, rowNumber) -> map(resultSet), OPEN, OffsetDateTime.now()), false);
    }

    public int reviewAllOpenNow() {
        return reviewItems(jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ?
                ORDER BY opened_at ASC
                LIMIT 100
                """, (resultSet, rowNumber) -> map(resultSet), OPEN), true);
    }

    public java.util.Optional<OpenPositionItem> find(long positionId) {
        return jdbcTemplate.query("SELECT * FROM open_positions WHERE id = ?",
                (resultSet, rowNumber) -> map(resultSet), positionId).stream().findFirst();
    }

    private java.util.Optional<OpenPositionItem> findBySymbol(String symbol) {
        return jdbcTemplate.query("""
                        SELECT * FROM open_positions
                        WHERE UPPER(symbol) = ?
                        ORDER BY opened_at DESC
                        LIMIT 1
                        """,
                (resultSet, rowNumber) -> map(resultSet), symbol.toUpperCase()).stream().findFirst();
    }

    private int reviewItems(List<OpenPositionItem> items, boolean forceRefresh) {
        if (items == null || items.isEmpty()) {
            return 0;
        }

        List<Stock> stocks = items.stream()
                .map(item -> new Stock(item.symbol(), item.companyName(), item.sector(), item.exchange()))
                .toList();
        marketDataProvider.prepareIntradayScan(stocks);
        try {
            MarketContext sharedMarketContext = safeMarketContext();
            return reviewItemsInParallel(items, forceRefresh, sharedMarketContext);
        } finally {
            marketDataProvider.finishIntradayScan();
        }
    }

    private boolean review(long positionId, boolean forceRefresh) {
        OpenPositionItem position = find(positionId).orElse(null);
        if (position == null || !OPEN.equalsIgnoreCase(position.status())) {
            return false;
        }
        marketDataProvider.prepareIntradayScan(List.of(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange())));
        try {
            return review(position, forceRefresh, safeMarketContext());
        } finally {
            marketDataProvider.finishIntradayScan();
        }
    }

    private int reviewItemsInParallel(List<OpenPositionItem> items, boolean forceRefresh, MarketContext marketContext) {
        int workers = Math.max(1, Math.min(Math.min(reviewParallelism, 8), items.size()));
        ExecutorService executor = Executors.newFixedThreadPool(workers, positionReviewThreadFactory());
        CompletionService<Boolean> completionService = new ExecutorCompletionService<>(executor);
        int submitted = 0;
        for (OpenPositionItem item : items) {
            completionService.submit(reviewTask(item, forceRefresh, marketContext));
            submitted++;
        }

        int updated = 0;
        try {
            for (int index = 0; index < submitted; index++) {
                Future<Boolean> future = completionService.take();
                if (Boolean.TRUE.equals(future.get())) {
                    updated++;
                }
            }
            return updated;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Position review was interrupted.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Position review failed: " + safeError(exception), exception);
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Boolean> reviewTask(OpenPositionItem item, boolean forceRefresh, MarketContext marketContext) {
        return () -> review(item, forceRefresh, marketContext);
    }

    private ThreadFactory positionReviewThreadFactory() {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, "position-review-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    private boolean review(OpenPositionItem position, boolean forceRefresh, MarketContext marketContext) {
        if (position == null || !OPEN.equalsIgnoreCase(position.status())) {
            return false;
        }

        OffsetDateTime now = OffsetDateTime.now();
        try {
            IntradaySnapshot snapshot = forceRefresh
                    ? delegatingMarketDataProvider.intradaySnapshot(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange()), true)
                    : marketDataProvider.intradaySnapshot(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange()));
            Stock stock = new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange());
            Candidate candidate = new Candidate(stock, CandidateSource.SCAN_UNIVERSE, "Tracked open position");

            int technicalScoreValue = TechnicalSignalCalculator.evaluate(position.side(), snapshot).score();
            double priceMovePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
            double intradayRangePercent = percent(snapshot.high() - snapshot.low(), snapshot.currentPrice());
            int volumeScoreValue = VolumeSignalCalculator.combinedScore(snapshot, priceMovePercent, intradayRangePercent);
            int riskScoreValue = riskScore(position, snapshot);
            BullishProbabilityCalculator.Result bullishResult = BullishProbabilityCalculator.evaluate(
                    snapshot, loadPreviousSnapshot(position.id()));
            ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(position.symbol(), position.exchange());
            PositionIntradayHealth health = intradayHealth(snapshot, quote, position.intradayHealth(), position.exchange(), now);

            AgentSummary market = marketContextAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);
            AgentSummary volumeLiquidity = volumeLiquidityAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);
            AgentSummary technical = technicalAnalysisAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);
            AgentSummary risk = riskManagementAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);

            List<AgentSummary> summaries = List.of(market, volumeLiquidity, technical, risk);
            PositionAdvice advice = advice(position, snapshot, marketContext, technical, volumeLiquidity, risk);
            List<String> evidence = new ArrayList<>(advice.evidence());
            evidence.addAll(healthEvidence(health));
            evidence.addAll(zerodhaQuoteRawEvidence(quote));
            evidence.add("Review mode: batch-prepared quotes, shared market context, candle-based stock review.");
            evidence.add("Position review workers: " + Math.max(1, Math.min(Math.min(reviewParallelism, 8), 100)));
            List<String> warnings = new ArrayList<>(advice.warnings());
            warnings.addAll(health.warnings());
            jdbcTemplate.update("""
                    UPDATE open_positions
                    SET current_price = ?, pnl_percent = ?, suggestion_action = ?, suggestion_strength = ?,
                        suggestion_summary = ?, review_evidence_json = ?, review_warnings_json = ?,
                        source_status = ?, review_count = review_count + 1,
                        last_reviewed_at = ?, next_review_at = ?, updated_at = ?, last_error = NULL,
                        bullish_probability_json = ?, prev_snapshot_json = ?, intraday_health_json = ?
                    WHERE id = ?
                    """,
                    snapshot.currentPrice(),
                    advice.pnlPercent(),
                    advice.suggestionAction(),
                    advice.suggestionStrength(),
                    advice.summary(),
                    toJson(evidence),
                    toJson(warnings),
                    snapshotSourceStatus(),
                    now,
                    nextReviewAt(now),
                    now,
                    toJson(bullishResult),
                    toJson(BullishProbabilityCalculator.toPreviousSnapshot(snapshot, bullishResult.totalScore(), now)),
                    toJson(health),
                    position.id()
            );
            return true;
        } catch (Exception exception) {
            jdbcTemplate.update("""
                    UPDATE open_positions
                    SET last_error = ?, last_reviewed_at = ?, next_review_at = ?, updated_at = ?
                    WHERE id = ?
                    """,
                    safeError(exception),
                    now,
                    nextReviewAt(now),
                    now,
                    position.id()
            );
            return false;
        }
    }

    private PositionAdvice advice(
            OpenPositionItem position,
            IntradaySnapshot snapshot,
            MarketContext marketContext,
            AgentSummary technical,
            AgentSummary volumeLiquidity,
            AgentSummary risk
    ) {
        double pnlPercent = pnlPercent(position.side(), position.entryPrice(), snapshot.currentPrice());
        double distanceToTarget1 = position.side().equalsIgnoreCase("BUY")
                ? percent(snapshot.currentPrice() - position.target1(), position.entryPrice())
                : percent(position.target1() - snapshot.currentPrice(), position.entryPrice());
        double distanceToStop = position.side().equalsIgnoreCase("BUY")
                ? percent(snapshot.currentPrice() - position.stopLoss(), position.entryPrice())
                : percent(position.stopLoss() - snapshot.currentPrice(), position.entryPrice());
        String marketBias = marketContext.marketBias();
        String technicalSignal = technical.signal().toLowerCase();
        String volumeLiquiditySignal = volumeLiquidity.signal().toLowerCase();
        List<String> warnings = new ArrayList<>(List.of(
                "Review is based on live price, VWAP, EMA, RSI, and market context."
        ));
        warnings.addAll(technical.warnings());
        warnings.addAll(volumeLiquidity.warnings());
        warnings.addAll(risk.warnings());

        String suggestionAction;
        String suggestionStrength;
        String summary;

        if (position.side().equalsIgnoreCase("BUY")) {
            if (snapshot.currentPrice() <= position.stopLoss() || pnlPercent <= -1.5) {
                suggestionAction = CUT_LOSS;
                suggestionStrength = "Strong";
                summary = "BUY position is slipping below risk tolerance. Exit now before the stop-loss is hit.";
            } else if (snapshot.currentPrice() >= position.target2() || pnlPercent >= 3.0) {
                suggestionAction = BOOK_PROFIT;
                suggestionStrength = "Strong";
                summary = "BUY position has reached strong profit territory. Book profit or trail aggressively.";
            } else if (snapshot.currentPrice() >= position.target1()
                    && technicalSignal.contains("strong buy")
                    && !marketBias.equalsIgnoreCase("Bearish")) {
                suggestionAction = TRAIL_STOP;
                suggestionStrength = "Moderate";
                summary = "BUY position is working. Trail the stop and let the trend continue if momentum holds.";
            } else if (technicalSignal.contains("overextended") || marketBias.equalsIgnoreCase("Bearish")) {
                suggestionAction = EXIT;
                suggestionStrength = "Moderate";
                summary = "BUY position is showing caution flags. Reduce exposure or exit on strength.";
            } else {
                suggestionAction = HOLD;
                suggestionStrength = "Moderate";
                summary = "BUY position is still valid. Hold while price stays above key support and VWAP.";
            }
        } else {
            if (snapshot.currentPrice() >= position.stopLoss() || pnlPercent <= -1.5) {
                suggestionAction = CUT_LOSS;
                suggestionStrength = "Strong";
                summary = "SELL position is moving against the short. Cover now before the stop-loss is hit.";
            } else if (snapshot.currentPrice() <= position.target2() || pnlPercent >= 3.0) {
                suggestionAction = BOOK_PROFIT;
                suggestionStrength = "Strong";
                summary = "SELL position has reached strong profit territory. Cover or trail the stop.";
            } else if (snapshot.currentPrice() <= position.target1()
                    && technicalSignal.contains("strong sell")
                    && !marketBias.equalsIgnoreCase("Bullish")) {
                suggestionAction = TRAIL_STOP;
                suggestionStrength = "Moderate";
                summary = "SELL position is working. Trail the stop and keep the short only while momentum stays weak.";
            } else if (technicalSignal.contains("overextended") || marketBias.equalsIgnoreCase("Bullish")) {
                suggestionAction = EXIT;
                suggestionStrength = "Moderate";
                summary = "SELL position is showing caution flags. Reduce exposure or exit on weakness.";
            } else {
                suggestionAction = HOLD;
                suggestionStrength = "Moderate";
                summary = "SELL position is still valid. Hold while price stays below key resistance and VWAP.";
            }
        }

        if (volumeLiquiditySignal.contains("reject") || volumeLiquiditySignal.contains("weak")) {
            suggestionStrength = "Caution";
            summary = summary + " Liquidity is weak, so keep size small.";
        }
        if (volumeLiquiditySignal.contains("normal volume")) {
            suggestionStrength = "Caution";
            summary = summary + " Volume confirmation is still normal, not explosive.";
        }
        if (Math.abs(distanceToTarget1) < 0.35) {
            summary = summary + " The first target is close enough to manage actively.";
        }
        if (Math.abs(distanceToStop) < 0.35) {
            summary = summary + " The stop-loss is close, so discipline matters.";
        }

        return new PositionAdvice(
                round(pnlPercent),
                suggestionAction,
                suggestionStrength,
                summary,
                warnings,
                List.of(
                        "Current price: Rs " + round(snapshot.currentPrice()),
                        "Entry price: Rs " + round(position.entryPrice()),
                        "P/L: " + round(pnlPercent) + "%",
                        "VWAP: Rs " + round(snapshot.vwap()),
                        "EMA9: Rs " + round(snapshot.ema9()),
                        "EMA20: Rs " + round(snapshot.ema20()),
                        "RSI: " + round(snapshot.rsi()),
                        "Relative volume: " + round(snapshot.relativeVolume()) + "x",
                        "Market bias: " + marketBias,
                        "Technical signal: " + technical.signal(),
                        "Volume & liquidity signal: " + volumeLiquidity.signal(),
                        "Risk signal: " + risk.signal()
                )
        );
    }

    private IntradayAgentContext reviewContext(MarketContext marketContext, IntradaySnapshot snapshot, OpenPositionItem position, int technicalScore, int volumeScore, int riskScore) {
        return new IntradayAgentContext(
                marketContext,
                snapshot,
                1,
                position.side(),
                technicalScore,
                volumeScore,
                riskScore,
                "Open Position Review",
                marketContext.sourceStatus(),
                "live"
        );
    }

    private PositionIntradayHealth intradayHealth(IntradaySnapshot snapshot, ZerodhaQuoteResponse quote, PositionIntradayHealth previousHealth, String exchange, OffsetDateTime now) {
        double dayChangePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
        double openGapPercent = percent(snapshot.open() - snapshot.previousClose(), snapshot.previousClose());
        double range = snapshot.high() - snapshot.low();
        double dayRangePositionPercent = range <= 0 ? 50 : (snapshot.currentPrice() - snapshot.low()) / range * 100;
        double distanceFromVwapPercent = percent(snapshot.currentPrice() - snapshot.vwap(), snapshot.vwap());
        Double quotePreviousClose = quote == null ? null : quote.close();
        Double netChange = resolvedNetChange(snapshot, quote);
        Double exchangeAveragePrice = quote == null ? null : quote.averagePrice();
        Double vwapSanityGapPercent = exchangeAveragePrice == null || exchangeAveragePrice <= 0
                ? null
                : percent(snapshot.vwap() - exchangeAveragePrice, exchangeAveragePrice);
        String emaTrendState = snapshot.ema9() >= snapshot.ema20() ? "EMA9 above EMA20" : "EMA9 below EMA20";
        String priceTrendState = priceTrendState(snapshot);
        String volumeShockLabel = volumeShockLabel(snapshot.relativeVolume());
        HistoricalTrendMetrics trendMetrics = historicalTrendMetrics(snapshot, quote, exchange);

        ZerodhaQuoteResponse.DepthLevel bestBidLevel = bestLevel(quote == null ? List.of() : quote.depthBuy());
        ZerodhaQuoteResponse.DepthLevel bestAskLevel = bestLevel(quote == null ? List.of() : quote.depthSell());
        Double bestBid = bestBidLevel == null ? null : bestBidLevel.price();
        Double bestAsk = bestAskLevel == null ? null : bestAskLevel.price();
        Double spreadPercent = bestBid == null || bestAsk == null || snapshot.currentPrice() <= 0
                ? null
                : (bestAsk - bestBid) / snapshot.currentPrice() * 100;
        Long buyDepthQuantity = depthQuantity(quote == null ? List.of() : quote.depthBuy());
        Long sellDepthQuantity = depthQuantity(quote == null ? List.of() : quote.depthSell());
        boolean hasBuyDepth = buyDepthQuantity != null && buyDepthQuantity > 0;
        boolean hasSellDepth = sellDepthQuantity != null && sellDepthQuantity > 0;
        Double orderBookImbalance = !hasBuyDepth || !hasSellDepth
                ? null
                : (buyDepthQuantity - sellDepthQuantity) * 100.0 / (buyDepthQuantity + sellDepthQuantity);
        OffsetDateTime quoteTimestamp = quote == null ? null : quote.timestamp();
        String quoteFreshness = quoteFreshness(quoteTimestamp, now);
        String orderBookSignal = orderBookSignal(orderBookImbalance, hasBuyDepth, hasSellDepth);
        String orderBookConfidence = orderBookConfidence(hasBuyDepth, hasSellDepth, quoteFreshness);
        Double lowerCircuitLimit = quote == null ? null : quote.lowerCircuitLimit();
        Double upperCircuitLimit = quote == null ? null : quote.upperCircuitLimit();
        Double distanceFromLowerCircuitPercent = lowerCircuitLimit == null || lowerCircuitLimit <= 0
                ? null
                : percent(snapshot.currentPrice() - lowerCircuitLimit, lowerCircuitLimit);
        Double distanceFromUpperCircuitPercent = upperCircuitLimit == null || upperCircuitLimit <= 0
                ? null
                : percent(upperCircuitLimit - snapshot.currentPrice(), snapshot.currentPrice());
        Long openInterest = quote == null ? null : quote.openInterest();
        Long previousOpenInterest = previousHealth == null ? null : previousHealth.openInterest();
        Long openInterestChange = openInterestChange(openInterest, previousOpenInterest);
        Double openInterestChangePercent = openInterestChangePercent(openInterestChange, previousOpenInterest);
        String futuresBuildUp = futuresBuildUp(dayChangePercent, openInterestChangePercent, openInterest);

        List<String> warnings = new ArrayList<>();
        if ("stale".equalsIgnoreCase(quoteFreshness) || "unknown".equalsIgnoreCase(quoteFreshness)) {
            warnings.add("Quote timestamp is " + quoteFreshness + "; confirm live data before acting.");
        }
        if (spreadPercent != null && spreadPercent > 0.15) {
            warnings.add("Spread is wide at " + round(spreadPercent) + "%; liquidity risk is elevated.");
        }
        if (snapshot.relativeVolume() < 0.8) {
            warnings.add("Relative volume is below normal, so price moves may be less reliable.");
        }
        if (Math.abs(distanceFromVwapPercent) > 1.5) {
            warnings.add("Price is stretched " + round(distanceFromVwapPercent) + "% from VWAP.");
        }
        if (!hasBuyDepth || !hasSellDepth) {
            warnings.add("Order book depth is incomplete; do not treat buy/sell pressure as a strong signal.");
        } else if (orderBookImbalance != null && Math.abs(orderBookImbalance) > 35) {
            warnings.add("Order book imbalance is " + orderBookSignal + " at " + round(orderBookImbalance) + "%.");
        }
        if (vwapSanityGapPercent != null && Math.abs(vwapSanityGapPercent) > 0.75) {
            warnings.add("Computed VWAP differs from exchange average price by " + round(vwapSanityGapPercent) + "%.");
        }
        if (trendMetrics.warning() != null) {
            warnings.add(trendMetrics.warning());
        }

        return new PositionIntradayHealth(
                round(snapshot.currentPrice()),
                round(snapshot.previousClose()),
                round(snapshot.open()),
                round(snapshot.high()),
                round(snapshot.low()),
                quotePreviousClose == null ? null : round(quotePreviousClose),
                netChange == null ? null : round(netChange),
                round(dayChangePercent),
                round(openGapPercent),
                round(dayRangePositionPercent),
                round(snapshot.vwap()),
                exchangeAveragePrice == null ? null : round(exchangeAveragePrice),
                vwapSanityGapPercent == null ? null : round(vwapSanityGapPercent),
                round(distanceFromVwapPercent),
                round(snapshot.ema9()),
                round(snapshot.ema20()),
                round(snapshot.rsi()),
                emaTrendState,
                priceTrendState,
                trendMetrics.atr() == null ? null : round(trendMetrics.atr()),
                trendMetrics.atrPercent() == null ? null : round(trendMetrics.atrPercent()),
                trendMetrics.atrStopDistance() == null ? null : round(trendMetrics.atrStopDistance()),
                trendMetrics.adx() == null ? null : round(trendMetrics.adx()),
                trendMetrics.plusDi() == null ? null : round(trendMetrics.plusDi()),
                trendMetrics.minusDi() == null ? null : round(trendMetrics.minusDi()),
                trendMetrics.trendStrengthLabel(),
                snapshot.volume(),
                snapshot.averageVolume(),
                round(snapshot.relativeVolume()),
                volumeShockLabel,
                quote == null ? null : quote.lastQuantity(),
                quote == null ? null : quote.buyQuantity(),
                quote == null ? null : quote.sellQuantity(),
                bestBid,
                bestBidLevel == null ? null : bestBidLevel.quantity(),
                bestBidLevel == null ? null : bestBidLevel.orders(),
                bestAsk,
                bestAskLevel == null ? null : bestAskLevel.quantity(),
                bestAskLevel == null ? null : bestAskLevel.orders(),
                spreadPercent == null ? null : round(spreadPercent),
                buyDepthQuantity,
                sellDepthQuantity,
                orderBookImbalance == null ? null : round(orderBookImbalance),
                orderBookSignal,
                orderBookConfidence,
                lowerCircuitLimit == null ? null : round(lowerCircuitLimit),
                upperCircuitLimit == null ? null : round(upperCircuitLimit),
                distanceFromLowerCircuitPercent == null ? null : round(distanceFromLowerCircuitPercent),
                distanceFromUpperCircuitPercent == null ? null : round(distanceFromUpperCircuitPercent),
                openInterest,
                quote == null ? null : quote.openInterestDayHigh(),
                quote == null ? null : quote.openInterestDayLow(),
                previousOpenInterest,
                openInterestChange,
                openInterestChangePercent == null ? null : round(openInterestChangePercent),
                futuresBuildUp,
                quoteTimestamp,
                quote == null ? null : quote.lastTradeTime(),
                quoteFreshness,
                warnings
        );
    }

    private List<String> healthEvidence(PositionIntradayHealth health) {
        if (health == null) {
            return List.of();
        }
        List<String> evidence = new ArrayList<>();
        evidence.add("Previous close: Rs " + round(health.previousClose()));
        if (health.netChange() != null) {
            evidence.add("Net change: Rs " + round(health.netChange()));
        }
        evidence.add("Day change: " + round(health.dayChangePercent()) + "%");
        evidence.add("Open gap: " + round(health.openGapPercent()) + "%");
        evidence.add("Day range position: " + round(health.dayRangePositionPercent()) + "%");
        if (health.exchangeAveragePrice() != null) {
            evidence.add("Exchange average price: Rs " + round(health.exchangeAveragePrice()));
        }
        if (health.vwapSanityGapPercent() != null) {
            evidence.add("Computed VWAP vs exchange average gap: " + round(health.vwapSanityGapPercent()) + "%");
        }
        evidence.add("Distance from VWAP: " + round(health.distanceFromVwapPercent()) + "%");
        evidence.add("EMA9: Rs " + round(health.ema9()));
        evidence.add("EMA20: Rs " + round(health.ema20()));
        evidence.add("RSI: " + round(health.rsi()));
        evidence.add("EMA trend: " + health.emaTrendState());
        evidence.add("Price trend: " + health.priceTrendState());
        if (health.atr() != null) {
            evidence.add("ATR: Rs " + round(health.atr()) + " (" + round(health.atrPercent()) + "%)");
        }
        if (health.adx() != null) {
            evidence.add("ADX trend strength: " + round(health.adx()) + " - " + health.trendStrengthLabel());
        }
        if (health.futuresBuildUp() != null && !health.futuresBuildUp().isBlank()) {
            evidence.add("F&O build-up: " + health.futuresBuildUp());
        }
        evidence.add("Volume shock: " + health.volumeShockLabel() + " (" + round(health.relativeVolume()) + "x)");
        if (health.spreadPercent() != null) {
            evidence.add("Bid/ask spread: " + round(health.spreadPercent()) + "%");
        }
        if (health.orderBookImbalancePercent() != null) {
            evidence.add("Order book: " + health.orderBookSignal() + " (" + round(health.orderBookImbalancePercent()) + "%, " + health.orderBookConfidence() + " confidence)");
        } else {
            evidence.add("Order book: " + health.orderBookSignal() + " (" + health.orderBookConfidence() + " confidence)");
        }
        evidence.add("Quote freshness: " + health.quoteFreshness());
        return evidence;
    }

    private List<String> zerodhaQuoteRawEvidence(ZerodhaQuoteResponse quote) {
        if (quote == null) {
            return List.of("Zerodha raw quote: unavailable");
        }
        List<String> evidence = new ArrayList<>();
        evidence.add("Zerodha instrument: " + quote.instrumentKey());
        if (quote.instrumentToken() != null) {
            evidence.add("Zerodha instrument token: " + quote.instrumentToken());
        }
        evidence.add("Zerodha quote status: " + quote.status() + " / " + quote.sourceStatus());
        if (quote.message() != null && !quote.message().isBlank()) {
            evidence.add("Zerodha quote message: " + quote.message());
        }
        if (!quote.depthBuy().isEmpty()) {
            evidence.add("Zerodha buy depth levels: " + depthLevelsText(quote.depthBuy()));
        }
        if (!quote.depthSell().isEmpty()) {
            evidence.add("Zerodha sell depth levels: " + depthLevelsText(quote.depthSell()));
        }
        return evidence;
    }

    private String depthLevelsText(List<ZerodhaQuoteResponse.DepthLevel> levels) {
        return levels.stream()
                .filter(level -> level.price() != null && level.price() > 0)
                .map(level -> "Rs " + round(level.price())
                        + " x " + (level.quantity() == null ? "-" : level.quantity())
                        + " (" + (level.orders() == null ? "-" : level.orders()) + " orders)")
                .toList()
                .toString();
    }

    private Long openInterestChange(Long openInterest, Long previousOpenInterest) {
        if (openInterest == null || openInterest <= 0 || previousOpenInterest == null || previousOpenInterest <= 0) {
            return null;
        }
        return openInterest - previousOpenInterest;
    }

    private Double openInterestChangePercent(Long openInterestChange, Long previousOpenInterest) {
        if (openInterestChange == null || previousOpenInterest == null || previousOpenInterest <= 0) {
            return null;
        }
        return percent(openInterestChange, previousOpenInterest);
    }

    private String futuresBuildUp(double priceChangePercent, Double openInterestChangePercent, Long openInterest) {
        if (openInterest == null || openInterest <= 0) {
            return "Not applicable for equity";
        }
        if (openInterestChangePercent == null) {
            return "Needs previous OI review";
        }
        if (priceChangePercent >= 0 && openInterestChangePercent >= 0) {
            return "Long buildup";
        }
        if (priceChangePercent < 0 && openInterestChangePercent >= 0) {
            return "Short buildup";
        }
        if (priceChangePercent >= 0) {
            return "Short covering";
        }
        return "Long unwinding";
    }

    private Double resolvedNetChange(IntradaySnapshot snapshot, ZerodhaQuoteResponse quote) {
        double referenceClose = quote != null && quote.close() != null && quote.close() > 0
                ? quote.close()
                : snapshot.previousClose();
        if (referenceClose <= 0) {
            return quote == null ? null : quote.netChange();
        }
        double computed = snapshot.currentPrice() - referenceClose;
        Double apiValue = quote == null ? null : quote.netChange();
        if (apiValue == null) {
            return computed;
        }
        boolean apiLooksZeroButPriceMoved = Math.abs(apiValue) < 0.005 && Math.abs(computed) >= 0.005;
        boolean apiLooksInconsistent = Math.abs(apiValue - computed) > Math.max(0.05, Math.abs(computed) * 0.20);
        return apiLooksZeroButPriceMoved || apiLooksInconsistent ? computed : apiValue;
    }

    private HistoricalTrendMetrics historicalTrendMetrics(IntradaySnapshot snapshot, ZerodhaQuoteResponse quote, String exchange) {
        try {
            String normalizedExchange = exchange == null || exchange.isBlank()
                    ? quote == null ? "NSE" : quote.exchange()
                    : exchange;
            StockCandlesResponse response = zerodhaHistoricalCandleService.candles(snapshot.symbol(), normalizedExchange, "5m", quote);
            if (response == null || !"live".equalsIgnoreCase(response.sourceStatus()) || response.candles().size() < 16) {
                return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Historical candles were unavailable, so ATR/ADX could not be calculated.");
            }
            return calculateTrendMetrics(response.candles(), snapshot.currentPrice());
        } catch (RuntimeException exception) {
            return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Historical candle trend metrics failed: " + safeError(exception));
        }
    }

    private HistoricalTrendMetrics calculateTrendMetrics(List<StockCandle> candles, double currentPrice) {
        int period = 14;
        if (candles == null || candles.size() <= period + 1) {
            return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Not enough candles for ATR/ADX.");
        }

        List<Double> trueRanges = new ArrayList<>();
        List<Double> plusDirectionalMoves = new ArrayList<>();
        List<Double> minusDirectionalMoves = new ArrayList<>();
        for (int index = 1; index < candles.size(); index++) {
            StockCandle current = candles.get(index);
            StockCandle previous = candles.get(index - 1);
            double highLow = current.high() - current.low();
            double highClose = Math.abs(current.high() - previous.close());
            double lowClose = Math.abs(current.low() - previous.close());
            trueRanges.add(Math.max(highLow, Math.max(highClose, lowClose)));

            double upMove = current.high() - previous.high();
            double downMove = previous.low() - current.low();
            plusDirectionalMoves.add(upMove > downMove && upMove > 0 ? upMove : 0);
            minusDirectionalMoves.add(downMove > upMove && downMove > 0 ? downMove : 0);
        }

        List<Double> dxValues = new ArrayList<>();
        Double latestAtr = null;
        Double latestPlusDi = null;
        Double latestMinusDi = null;
        for (int endExclusive = period; endExclusive <= trueRanges.size(); endExclusive++) {
            int start = endExclusive - period;
            double atr = average(trueRanges.subList(start, endExclusive));
            double plusDm = average(plusDirectionalMoves.subList(start, endExclusive));
            double minusDm = average(minusDirectionalMoves.subList(start, endExclusive));
            if (atr <= 0) {
                continue;
            }
            double plusDi = plusDm / atr * 100;
            double minusDi = minusDm / atr * 100;
            double diTotal = plusDi + minusDi;
            if (diTotal <= 0) {
                continue;
            }
            double dx = Math.abs(plusDi - minusDi) / diTotal * 100;
            dxValues.add(dx);
            latestAtr = atr;
            latestPlusDi = plusDi;
            latestMinusDi = minusDi;
        }

        if (latestAtr == null || dxValues.isEmpty()) {
            return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Historical candles did not contain enough movement for ATR/ADX.");
        }

        int adxWindow = Math.min(period, dxValues.size());
        double adx = average(dxValues.subList(dxValues.size() - adxWindow, dxValues.size()));
        double atrPercent = currentPrice <= 0 ? 0 : latestAtr / currentPrice * 100;
        double atrStopDistance = latestAtr * 1.5;
        return new HistoricalTrendMetrics(
                latestAtr,
                atrPercent,
                atrStopDistance,
                adx,
                latestPlusDi,
                latestMinusDi,
                trendStrengthLabel(adx, latestPlusDi, latestMinusDi),
                null
        );
    }

    private double average(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        return values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private String trendStrengthLabel(double adx, double plusDi, double minusDi) {
        String direction = plusDi >= minusDi ? "bullish" : "bearish";
        if (adx >= 35) {
            return "Strong " + direction + " trend";
        }
        if (adx >= 25) {
            return "Trending " + direction;
        }
        if (adx >= 18) {
            return "Developing " + direction + " trend";
        }
        return "Choppy / weak trend";
    }

    private String priceTrendState(IntradaySnapshot snapshot) {
        if (snapshot.currentPrice() >= snapshot.vwap() && snapshot.currentPrice() >= snapshot.ema9() && snapshot.ema9() >= snapshot.ema20()) {
            return "Bullish continuation";
        }
        if (snapshot.currentPrice() <= snapshot.vwap() && snapshot.currentPrice() <= snapshot.ema9() && snapshot.ema9() <= snapshot.ema20()) {
            return "Bearish continuation";
        }
        if (snapshot.currentPrice() >= snapshot.vwap()) {
            return "Above VWAP, mixed EMA";
        }
        return "Below VWAP, mixed EMA";
    }

    private String volumeShockLabel(double relativeVolume) {
        if (relativeVolume >= 3.0) return "Extreme";
        if (relativeVolume >= 2.0) return "High";
        if (relativeVolume >= 1.2) return "Rising";
        if (relativeVolume >= 0.8) return "Normal";
        return "Weak";
    }

    private String orderBookSignal(Double imbalance, boolean hasBuyDepth, boolean hasSellDepth) {
        if (!hasBuyDepth && !hasSellDepth) return "Depth unavailable";
        if (!hasBuyDepth) return "Buyer depth missing";
        if (!hasSellDepth) return "Seller depth missing";
        if (imbalance == null) return "Unavailable";
        if (imbalance >= 25) return "Buyer pressure";
        if (imbalance <= -25) return "Seller pressure";
        return "Balanced";
    }

    private String orderBookConfidence(boolean hasBuyDepth, boolean hasSellDepth, String quoteFreshness) {
        if (!hasBuyDepth || !hasSellDepth) {
            return "Low - incomplete depth";
        }
        if ("live".equalsIgnoreCase(quoteFreshness) || "recent".equalsIgnoreCase(quoteFreshness)) {
            return "High";
        }
        return "Medium - stale quote";
    }

    private ZerodhaQuoteResponse.DepthLevel bestLevel(List<ZerodhaQuoteResponse.DepthLevel> levels) {
        if (levels == null || levels.isEmpty()) {
            return null;
        }
        return levels.stream()
                .filter(level -> level.price() != null && level.price() > 0)
                .findFirst()
                .orElse(null);
    }

    private Long depthQuantity(List<ZerodhaQuoteResponse.DepthLevel> levels) {
        if (levels == null || levels.isEmpty()) {
            return null;
        }
        return levels.stream()
                .map(ZerodhaQuoteResponse.DepthLevel::quantity)
                .filter(value -> value != null && value > 0)
                .mapToLong(Long::longValue)
                .sum();
    }

    private String quoteFreshness(OffsetDateTime quoteTimestamp, OffsetDateTime now) {
        if (quoteTimestamp == null) {
            return "unknown";
        }
        long seconds = Math.abs(Duration.between(quoteTimestamp, now).toSeconds());
        if (seconds <= 30) return "live";
        if (seconds <= 180) return "recent";
        return "stale";
    }

    private int riskScore(OpenPositionItem position, IntradaySnapshot snapshot) {
        double pnl = pnlPercent(position.side(), position.entryPrice(), snapshot.currentPrice());
        int score = 5;
        if (pnl >= 2.0) {
            score += 2;
        } else if (pnl >= 0.5) {
            score += 1;
        } else if (pnl <= -1.0) {
            score -= 2;
        }
        double rangePercent = percent(snapshot.high() - snapshot.low(), snapshot.currentPrice());
        if (rangePercent > 4.0) {
            score -= 1;
        }
        if (snapshot.rsi() > 75 || snapshot.rsi() < 25) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    private MarketContext safeMarketContext() {
        try {
            return marketDataProvider.marketContext();
        } catch (Exception exception) {
            return new MarketContext(
                    "Neutral",
                    "Medium",
                    "Buy",
                    0,
                    0,
                    0,
                    "Live market context unavailable; using position-level review only.",
                    0,
                    0,
                    0,
                    List.of(),
                    List.of(),
                    "unavailable",
                    OffsetDateTime.now()
            );
        }
    }

    private String snapshotSourceStatus() {
        return "live";
    }

    private OffsetDateTime nextReviewAt(OffsetDateTime now) {
        return now.plus(reviewDelay);
    }

    private String safeError(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    private OpenPositionItem map(ResultSet resultSet) throws SQLException {
        return new OpenPositionItem(
                resultSet.getLong("id"),
                resultSet.getString("scan_id"),
                resultSet.getString("symbol"),
                resultSet.getString("company_name"),
                resultSet.getString("sector"),
                resultSet.getString("exchange"),
                resultSet.getString("side"),
                resultSet.getString("status"),
                resultSet.getInt("quantity"),
                resultSet.getString("origin_action"),
                resultSet.getInt("origin_rank"),
                resultSet.getInt("origin_confidence"),
                resultSet.getDouble("entry_price"),
                resultSet.getDouble("target1"),
                resultSet.getDouble("target2"),
                resultSet.getDouble("stop_loss"),
                nullableDouble(resultSet, "current_price"),
                nullableDouble(resultSet, "pnl_percent"),
                resultSet.getString("suggestion_action"),
                resultSet.getString("suggestion_strength"),
                resultSet.getString("suggestion_summary"),
                readJsonList(resultSet, "review_evidence_json"),
                readJsonList(resultSet, "review_warnings_json"),
                resultSet.getString("source_status"),
                resultSet.getInt("review_count"),
                resultSet.getObject("opened_at", OffsetDateTime.class),
                resultSet.getObject("last_reviewed_at", OffsetDateTime.class),
                resultSet.getObject("next_review_at", OffsetDateTime.class),
                resultSet.getObject("closed_at", OffsetDateTime.class),
                resultSet.getString("last_error"),
                readBullishProbability(resultSet, "bullish_probability_json"),
                readIntradayHealth(resultSet, "intraday_health_json")
        );
    }

    private Double nullableDouble(ResultSet resultSet, String column) throws SQLException {
        double value = resultSet.getDouble(column);
        return resultSet.wasNull() ? null : value;
    }

    private BullishProbabilityCalculator.Result readBullishProbability(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, BullishProbabilityCalculator.Result.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private PositionIntradayHealth readIntradayHealth(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PositionIntradayHealth.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private BullishProbabilityCalculator.PreviousSnapshot loadPreviousSnapshot(long positionId) {
        String json = jdbcTemplate.queryForObject(
                "SELECT prev_snapshot_json FROM open_positions WHERE id = ?", String.class, positionId);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, BullishProbabilityCalculator.PreviousSnapshot.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private List<String> readJsonList(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException exception) {
            return List.of(json);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize open position review", exception);
        }
    }

    private double pnlPercent(String side, double entryPrice, double currentPrice) {
        if (entryPrice == 0) {
            return 0;
        }
        double raw = ((currentPrice - entryPrice) / entryPrice) * 100;
        return "SELL".equalsIgnoreCase(side) ? -raw : raw;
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

    private record PositionAdvice(
            double pnlPercent,
            String suggestionAction,
            String suggestionStrength,
            String summary,
            List<String> warnings,
            List<String> evidence
    ) {
    }

    private record ManualEntryValidation(
            double entryPrice,
            Double livePrice,
            double driftPercent,
            String warning
    ) {
    }

    private record HistoricalTrendMetrics(
            Double atr,
            Double atrPercent,
            Double atrStopDistance,
            Double adx,
            Double plusDi,
            Double minusDi,
            String trendStrengthLabel,
            String warning
    ) {
    }
}
