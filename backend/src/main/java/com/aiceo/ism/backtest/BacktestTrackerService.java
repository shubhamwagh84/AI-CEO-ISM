package com.aiceo.ism.backtest;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.scan.ScanResult;
import com.aiceo.ism.scan.StockOpportunity;

@Service
public class BacktestTrackerService {
    private static final String PENDING = "pending";
    private static final String OPEN = "open";
    private static final String CHECKED = "checked";
    private static final String COMPLETE = "complete";

    private final JdbcTemplate jdbcTemplate;
    private final MarketDataProvider marketDataProvider;

    public BacktestTrackerService(JdbcTemplate jdbcTemplate, MarketDataProvider marketDataProvider) {
        this.jdbcTemplate = jdbcTemplate;
        this.marketDataProvider = marketDataProvider;
    }

    @PostConstruct
    void ensureSchema() {
        jdbcTemplate.execute("ALTER TABLE opportunity_backtests ADD COLUMN IF NOT EXISTS last_error CLOB");
    }

    public void createPendingTrackers(ScanResult result) {
        OffsetDateTime now = OffsetDateTime.now();
        for (StockOpportunity opportunity : result.opportunities()) {
            jdbcTemplate.update("""
                    INSERT INTO opportunity_backtests (
                        scan_id, symbol, action, recommendation_rank, recommended_at,
                        entry_price, target1, target2, stop_loss, recommendation_price,
                        confidence, qa_status, status,
                        checkpoint_5m_status, checkpoint_15m_status, checkpoint_30m_status,
                        checkpoint_1h_status, checkpoint_eod_status,
                        highest_price, lowest_price, max_favorable_percent, max_adverse_percent,
                        outcome, created_at, updated_at, last_error
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    result.scanId(),
                    opportunity.symbol(),
                    opportunity.action(),
                    opportunity.rank(),
                    opportunity.lastUpdated(),
                    opportunity.entryPrice(),
                    opportunity.target1(),
                    opportunity.target2(),
                    opportunity.stopLoss(),
                    opportunity.currentPrice(),
                    opportunity.confidence(),
                    opportunity.qaStatus(),
                    OPEN,
                    PENDING,
                    PENDING,
                    PENDING,
                    PENDING,
                    PENDING,
                    opportunity.currentPrice(),
                    opportunity.currentPrice(),
                    0.0,
                    0.0,
                    "pending",
                    now,
                    now,
                    null
            );
        }
    }

    @Scheduled(fixedDelayString = "${app.backtest.update-fixed-delay-ms:60000}")
    public void updateDueCheckpoints() {
        List<BacktestRow> dueRows = dueRows(100);
        for (BacktestRow row : dueRows) {
            updateDueCheckpoints(row, OffsetDateTime.now());
        }
    }

    public int updateDueCheckpointsNow() {
        List<BacktestRow> dueRows = dueRows(200);
        OffsetDateTime now = OffsetDateTime.now();
        int updated = 0;
        for (BacktestRow row : dueRows) {
            if (updateDueCheckpoints(row, now)) {
                updated++;
            }
        }
        return updated;
    }

    public List<OpportunityBacktestItem> latest(int limit) {
        return jdbcTemplate.query("""
                SELECT *
                FROM opportunity_backtests
                ORDER BY recommended_at DESC, recommendation_rank ASC
                LIMIT ?
                """, (resultSet, rowNumber) -> mapRow(resultSet), Math.max(1, Math.min(limit, 200)));
    }

    public List<OpportunityBacktestItem> forScan(String scanId) {
        return jdbcTemplate.query("""
                SELECT *
                FROM opportunity_backtests
                WHERE scan_id = ?
                ORDER BY recommendation_rank ASC
                """, (resultSet, rowNumber) -> mapRow(resultSet), scanId);
    }

    private OpportunityBacktestItem mapRow(ResultSet resultSet) throws SQLException {
        return new OpportunityBacktestItem(
                resultSet.getString("scan_id"),
                resultSet.getString("symbol"),
                resultSet.getString("action"),
                resultSet.getInt("recommendation_rank"),
                resultSet.getObject("recommended_at", OffsetDateTime.class),
                resultSet.getDouble("entry_price"),
                resultSet.getDouble("target1"),
                resultSet.getDouble("target2"),
                resultSet.getDouble("stop_loss"),
                resultSet.getDouble("recommendation_price"),
                resultSet.getInt("confidence"),
                resultSet.getString("qa_status"),
                resultSet.getString("status"),
                List.of(
                        checkpoint(resultSet, "5m", "checkpoint_5m"),
                        checkpoint(resultSet, "15m", "checkpoint_15m"),
                        checkpoint(resultSet, "30m", "checkpoint_30m"),
                        checkpoint(resultSet, "1h", "checkpoint_1h"),
                        checkpoint(resultSet, "EOD", "checkpoint_eod")
                ),
                nullableDouble(resultSet, "highest_price"),
                nullableDouble(resultSet, "lowest_price"),
                nullableDouble(resultSet, "max_favorable_percent"),
                nullableDouble(resultSet, "max_adverse_percent"),
                resultSet.getString("outcome"),
                resultSet.getObject("updated_at", OffsetDateTime.class),
                resultSet.getString("last_error")
        );
    }

    private List<BacktestRow> dueRows(int limit) {
        OffsetDateTime now = OffsetDateTime.now();
        boolean eodDue = !now.isBefore(eodCutoff(now));
        return jdbcTemplate.query("""
                SELECT *
                FROM opportunity_backtests
                WHERE status = ?
                  AND (
                    (checkpoint_5m_status = ? AND recommended_at <= ?)
                    OR (checkpoint_15m_status = ? AND recommended_at <= ?)
                    OR (checkpoint_30m_status = ? AND recommended_at <= ?)
                    OR (checkpoint_1h_status = ? AND recommended_at <= ?)
                    OR (? = TRUE AND checkpoint_eod_status = ? AND recommended_at <= ?)
                  )
                ORDER BY recommended_at ASC, recommendation_rank ASC
                LIMIT ?
                """, (resultSet, rowNumber) -> new BacktestRow(
                resultSet.getLong("id"),
                resultSet.getString("symbol"),
                resultSet.getString("action"),
                resultSet.getObject("recommended_at", OffsetDateTime.class),
                resultSet.getDouble("recommendation_price"),
                resultSet.getDouble("highest_price"),
                resultSet.getDouble("lowest_price"),
                resultSet.getDouble("target1"),
                resultSet.getDouble("target2"),
                resultSet.getDouble("stop_loss"),
                resultSet.getString("checkpoint_5m_status"),
                resultSet.getString("checkpoint_15m_status"),
                resultSet.getString("checkpoint_30m_status"),
                resultSet.getString("checkpoint_1h_status"),
                resultSet.getString("checkpoint_eod_status")
        ), OPEN,
                PENDING, now.minusMinutes(5),
                PENDING, now.minusMinutes(15),
                PENDING, now.minusMinutes(30),
                PENDING, now.minusHours(1),
                eodDue, PENDING, eodCutoff(now),
                Math.max(1, Math.min(limit, 500)));
    }

    private boolean updateDueCheckpoints(BacktestRow row, OffsetDateTime now) {
        List<CheckpointDue> checkpoints = dueCheckpoints(row, now);
        if (checkpoints.isEmpty()) {
            return false;
        }

        IntradaySnapshot snapshot;
        try {
            snapshot = marketDataProvider.intradaySnapshot(row.symbol());
        } catch (Exception exception) {
            jdbcTemplate.update(
                    "UPDATE opportunity_backtests SET last_error = ?, updated_at = ? WHERE id = ?",
                    safeError(exception),
                    now,
                    row.id()
            );
            return false;
        }

        double price = snapshot.currentPrice();
        double highest = Math.max(nullSafe(row.highestPrice(), price), snapshot.high());
        double lowest = Math.min(nullSafe(row.lowestPrice(), price), snapshot.low());
        double favorable = favorablePercent(row.action(), row.recommendationPrice(), highest, lowest);
        double adverse = adversePercent(row.action(), row.recommendationPrice(), highest, lowest);
        String outcome = outcome(row.action(), row.target1(), row.target2(), row.stopLoss(), highest, lowest);
        String status = checkpoints.stream().anyMatch(checkpoint -> checkpoint.prefix().equals("checkpoint_eod")) ? COMPLETE : OPEN;

        StringBuilder sql = new StringBuilder("""
                UPDATE opportunity_backtests
                SET highest_price = ?,
                    lowest_price = ?,
                    max_favorable_percent = ?,
                    max_adverse_percent = ?,
                    outcome = ?,
                    status = ?,
                    updated_at = ?,
                    last_error = NULL
                """);
        List<Object> params = new ArrayList<>(List.of(
                highest,
                lowest,
                favorable,
                adverse,
                outcome,
                status,
                now
        ));

        for (CheckpointDue checkpoint : checkpoints) {
            sql.append(", ")
                    .append(checkpoint.prefix()).append("_status = ?, ")
                    .append(checkpoint.prefix()).append("_price = ?, ")
                    .append(checkpoint.prefix()).append("_return_percent = ?, ")
                    .append(checkpoint.prefix()).append("_checked_at = ?");
            params.add(CHECKED);
            params.add(price);
            params.add(returnPercent(row.action(), row.recommendationPrice(), price));
            params.add(now);
        }

        sql.append(" WHERE id = ?");
        params.add(row.id());
        jdbcTemplate.update(sql.toString(), params.toArray());
        return true;
    }

    private List<CheckpointDue> dueCheckpoints(BacktestRow row, OffsetDateTime now) {
        List<CheckpointDue> checkpoints = new ArrayList<>();
        addIfDue(checkpoints, "checkpoint_5m", row.checkpoint5mStatus(), row.recommendedAt(), now, Duration.ofMinutes(5));
        addIfDue(checkpoints, "checkpoint_15m", row.checkpoint15mStatus(), row.recommendedAt(), now, Duration.ofMinutes(15));
        addIfDue(checkpoints, "checkpoint_30m", row.checkpoint30mStatus(), row.recommendedAt(), now, Duration.ofMinutes(30));
        addIfDue(checkpoints, "checkpoint_1h", row.checkpoint1hStatus(), row.recommendedAt(), now, Duration.ofHours(1));
        if (PENDING.equalsIgnoreCase(row.checkpointEodStatus()) && !now.isBefore(eodCutoff(row.recommendedAt()))) {
            checkpoints.add(new CheckpointDue("checkpoint_eod"));
        }
        return checkpoints;
    }

    private void addIfDue(List<CheckpointDue> checkpoints, String prefix, String status, OffsetDateTime recommendedAt, OffsetDateTime now, Duration delay) {
        if (PENDING.equalsIgnoreCase(status) && !now.isBefore(recommendedAt.plus(delay))) {
            checkpoints.add(new CheckpointDue(prefix));
        }
    }

    private OffsetDateTime eodCutoff(OffsetDateTime dateTime) {
        return dateTime.withHour(15).withMinute(30).withSecond(0).withNano(0);
    }

    private double returnPercent(String action, double basePrice, double currentPrice) {
        if (basePrice == 0) {
            return 0;
        }
        double raw = ((currentPrice - basePrice) / basePrice) * 100;
        return round("SELL".equalsIgnoreCase(action) ? -raw : raw);
    }

    private double favorablePercent(String action, double basePrice, double highest, double lowest) {
        return "SELL".equalsIgnoreCase(action)
                ? returnPercent(action, basePrice, lowest)
                : returnPercent(action, basePrice, highest);
    }

    private double adversePercent(String action, double basePrice, double highest, double lowest) {
        return "SELL".equalsIgnoreCase(action)
                ? returnPercent(action, basePrice, highest)
                : returnPercent(action, basePrice, lowest);
    }

    private String outcome(String action, double target1, double target2, double stopLoss, double highest, double lowest) {
        if ("BUY".equalsIgnoreCase(action)) {
            if (highest >= target2) {
                return "target2_hit";
            }
            if (highest >= target1) {
                return "target1_hit";
            }
            if (lowest <= stopLoss) {
                return "stop_loss_hit";
            }
            return "open";
        }
        if ("SELL".equalsIgnoreCase(action)) {
            if (lowest <= target2) {
                return "target2_hit";
            }
            if (lowest <= target1) {
                return "target1_hit";
            }
            if (highest >= stopLoss) {
                return "stop_loss_hit";
            }
            return "open";
        }
        return "not_applicable";
    }

    private double nullSafe(double value, double fallback) {
        return Double.isNaN(value) ? fallback : value;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String safeError(Exception exception) {
        String message = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }

    private BacktestCheckpoint checkpoint(ResultSet resultSet, String label, String prefix) throws SQLException {
        return new BacktestCheckpoint(
                label,
                resultSet.getString(prefix + "_status"),
                nullableDouble(resultSet, prefix + "_price"),
                nullableDouble(resultSet, prefix + "_return_percent"),
                resultSet.getObject(prefix + "_checked_at", OffsetDateTime.class)
        );
    }

    private Double nullableDouble(ResultSet resultSet, String column) throws SQLException {
        double value = resultSet.getDouble(column);
        return resultSet.wasNull() ? null : value;
    }

    private record BacktestRow(
            long id,
            String symbol,
            String action,
            OffsetDateTime recommendedAt,
            double recommendationPrice,
            double highestPrice,
            double lowestPrice,
            double target1,
            double target2,
            double stopLoss,
            String checkpoint5mStatus,
            String checkpoint15mStatus,
            String checkpoint30mStatus,
            String checkpoint1hStatus,
            String checkpointEodStatus
    ) {
    }

    private record CheckpointDue(String prefix) {
    }
}
