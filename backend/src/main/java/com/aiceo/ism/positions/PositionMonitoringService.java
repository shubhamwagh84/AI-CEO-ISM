package com.aiceo.ism.positions;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.annotation.PostConstruct;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.agents.LiquidityFilterAgent;
import com.aiceo.ism.agents.MarketContextAgent;
import com.aiceo.ism.agents.IntradayAgentContext;
import com.aiceo.ism.agents.RiskManagementAgent;
import com.aiceo.ism.agents.TechnicalAnalysisAgent;
import com.aiceo.ism.agents.VolumeShockAgent;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.DelegatingMarketDataProvider;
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
    private final LiquidityFilterAgent liquidityFilterAgent;
    private final VolumeShockAgent volumeShockAgent;
    private final TechnicalAnalysisAgent technicalAnalysisAgent;
    private final RiskManagementAgent riskManagementAgent;

    public PositionMonitoringService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            MarketDataProvider marketDataProvider,
            DelegatingMarketDataProvider delegatingMarketDataProvider,
            MarketContextAgent marketContextAgent,
            LiquidityFilterAgent liquidityFilterAgent,
            VolumeShockAgent volumeShockAgent,
            TechnicalAnalysisAgent technicalAnalysisAgent,
            RiskManagementAgent riskManagementAgent
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.marketDataProvider = marketDataProvider;
        this.delegatingMarketDataProvider = delegatingMarketDataProvider;
        this.marketContextAgent = marketContextAgent;
        this.liquidityFilterAgent = liquidityFilterAgent;
        this.volumeShockAgent = volumeShockAgent;
        this.technicalAnalysisAgent = technicalAnalysisAgent;
        this.riskManagementAgent = riskManagementAgent;
    }

    @PostConstruct
    void ensureSchema() {
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS exchange VARCHAR(20) DEFAULT 'NSE'");
        jdbcTemplate.execute("UPDATE open_positions SET exchange = 'NSE' WHERE exchange IS NULL OR exchange = ''");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS last_error CLOB");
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
        String reviewEvidence = toJson(List.of(
                "Position opened from CEO opportunity rank " + request.originRank(),
                "User executed side: " + request.side().toUpperCase(),
                "Entry price recorded at Rs " + round(request.entryPrice())
        ));
        String reviewWarnings = toJson(List.of("Position will be rechecked automatically every few minutes while it remains open."));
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
                request.scanId(),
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
                request.entryPrice(),
                request.target1(),
                request.target2(),
                request.stopLoss(),
                request.entryPrice(),
                0.0,
                HOLD,
                "Moderate",
                "Position opened. Awaiting first scheduled review.",
                reviewEvidence,
                reviewWarnings,
                "live",
                0,
                now,
                null,
                now.plusMinutes(4),
                null,
                now,
                null
        );
        return findBySymbol(request.symbol()).orElseThrow(() -> new IllegalStateException("Unable to create open position."));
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

    @Scheduled(fixedDelayString = "${app.positions.review-fixed-delay-ms:240000}")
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
        int updated = 0;
        for (OpenPositionItem item : items) {
            if (review(item.id(), forceRefresh)) {
                updated++;
            }
        }
        return updated;
    }

    private boolean review(long positionId, boolean forceRefresh) {
        OpenPositionItem position = find(positionId).orElse(null);
        if (position == null || !OPEN.equalsIgnoreCase(position.status())) {
            return false;
        }

        OffsetDateTime now = OffsetDateTime.now();
        try {
            IntradaySnapshot snapshot = forceRefresh
                    ? delegatingMarketDataProvider.intradaySnapshot(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange()), true)
                    : marketDataProvider.intradaySnapshot(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange()));
            MarketContext marketContext = safeMarketContext(snapshot);
            Stock stock = new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange());
            Candidate candidate = new Candidate(stock, CandidateSource.SCAN_UNIVERSE, "Tracked open position");

            AgentSummary market = marketContextAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 7, 6, 6), now);
            AgentSummary liquidity = liquidityFilterAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 6, 7, 6), now);
            AgentSummary volume = volumeShockAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 7, 8, 6), now);
            AgentSummary technical = technicalAnalysisAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 8, 7, 6), now);
            AgentSummary risk = riskManagementAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, 6, 6, riskScore(position, snapshot)), now);

            List<AgentSummary> summaries = List.of(market, liquidity, volume, technical, risk);
            PositionAdvice advice = advice(position, snapshot, marketContext, technical, volume, liquidity, risk);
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
                    toJson(advice.evidence()),
                    toJson(advice.warnings()),
                    snapshotSourceStatus(),
                    now,
                    now.plusMinutes(4),
                    now,
                    positionId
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
                    now.plusMinutes(4),
                    now,
                    positionId
            );
            return false;
        }
    }

    private PositionAdvice advice(
            OpenPositionItem position,
            IntradaySnapshot snapshot,
            MarketContext marketContext,
            AgentSummary technical,
            AgentSummary volume,
            AgentSummary liquidity,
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
        String volumeSignal = volume.signal().toLowerCase();
        String liquiditySignal = liquidity.signal().toLowerCase();
        List<String> warnings = new ArrayList<>(List.of(
                "Review is based on live price, VWAP, EMA, RSI, and market context."
        ));
        warnings.addAll(technical.warnings());
        warnings.addAll(volume.warnings());
        warnings.addAll(liquidity.warnings());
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

        if (liquiditySignal.contains("reject") || liquiditySignal.contains("weak")) {
            suggestionStrength = "Caution";
            summary = summary + " Liquidity is weak, so keep size small.";
        }
        if (volumeSignal.contains("normal volume")) {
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
                        "Volume signal: " + volume.signal(),
                        "Liquidity signal: " + liquidity.signal(),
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

    private MarketContext safeMarketContext(IntradaySnapshot snapshot) {
        try {
            return marketDataProvider.marketContext();
        } catch (Exception exception) {
            String preferredSide = snapshot.currentPrice() >= snapshot.vwap() ? "Buy" : "Sell";
            return new MarketContext(
                    "Neutral",
                    "Medium",
                    preferredSide,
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
}
