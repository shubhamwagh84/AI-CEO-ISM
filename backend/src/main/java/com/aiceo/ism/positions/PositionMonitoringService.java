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
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.DelegatingMarketDataProvider;
import com.aiceo.ism.market.ZerodhaQuoteResponse;
import com.aiceo.ism.market.ZerodhaQuoteService;
import com.aiceo.ism.stocks.Stock;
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
    }

    public List<OpenPositionItem> list(String status) {
        if (status == null || status.isBlank() || "OPEN".equalsIgnoreCase(status)) {
            return jdbcTemplate.query("""
                    SELECT * FROM open_positions
                    WHERE status = ?
                    ORDER BY COALESCE(next_review_at, opened_at) ASC, opened_at DESC
                    """, (resultSet, rowNumber) -> map(resultSet), OPEN);
        }
        if ("ALL".equalsIgnoreCase(status)) {
            return jdbcTemplate.query("""
                    SELECT * FROM open_positions
                    ORDER BY opened_at DESC, id DESC
                    """, (resultSet, rowNumber) -> map(resultSet));
        }
        return jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ?
                ORDER BY COALESCE(next_review_at, opened_at) ASC, opened_at DESC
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
                    closed_at, updated_at, last_error
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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

            AgentSummary market = marketContextAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 7, 6, 6), now);
            AgentSummary volumeLiquidity = volumeLiquidityAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 7, 8, 6), now);
            AgentSummary technical = technicalAnalysisAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 8, 7, 6), now);
            AgentSummary risk = riskManagementAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 6, 6, riskScore(position, snapshot)), now);

            List<AgentSummary> summaries = List.of(market, volumeLiquidity, technical, risk);
            PositionAdvice advice = advice(position, snapshot, marketContext, technical, volumeLiquidity, risk);
            List<String> evidence = new ArrayList<>(advice.evidence());
            evidence.add("Review mode: batch-prepared quotes, shared market context, candle-based stock review.");
            evidence.add("Position review workers: " + Math.max(1, Math.min(Math.min(reviewParallelism, 8), 100)));
            jdbcTemplate.update("""
                    UPDATE open_positions
                    SET current_price = ?, pnl_percent = ?, suggestion_action = ?, suggestion_strength = ?,
                        suggestion_summary = ?, review_evidence_json = ?, review_warnings_json = ?,
                        source_status = ?, review_count = review_count + 1,
                        last_reviewed_at = ?, next_review_at = ?, updated_at = ?, last_error = NULL
                    WHERE id = ?
                    """,
                    snapshot.currentPrice(),
                    advice.pnlPercent(),
                    advice.suggestionAction(),
                    advice.suggestionStrength(),
                    advice.summary(),
                    toJson(evidence),
                    toJson(advice.warnings()),
                    snapshotSourceStatus(),
                    now,
                    nextReviewAt(now),
                    now,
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
                resultSet.getString("last_error")
        );
    }

    private Double nullableDouble(ResultSet resultSet, String column) throws SQLException {
        double value = resultSet.getDouble(column);
        return resultSet.wasNull() ? null : value;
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
}
