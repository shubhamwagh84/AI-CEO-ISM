package com.aiceo.ism.signals;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SignalIngestionRunRepository {
    private final JdbcTemplate jdbcTemplate;

    public SignalIngestionRunRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insertStarted(SignalIngestionRun run) {
        jdbcTemplate.update("""
                INSERT INTO signal_ingestion_runs (
                    run_id, source_type, trigger_type, status, started_at, completed_at,
                    symbols_checked, announcements_ingested, message, error
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                run.runId(),
                run.sourceType(),
                run.triggerType(),
                run.status(),
                run.startedAt(),
                run.completedAt(),
                run.symbolsChecked(),
                run.announcementsIngested(),
                run.message(),
                run.error()
        );
    }

    public void complete(String runId, String status, OffsetDateTime completedAt, int symbolsChecked,
                         int announcementsIngested, String message, String error) {
        jdbcTemplate.update("""
                UPDATE signal_ingestion_runs
                SET status = ?,
                    completed_at = ?,
                    symbols_checked = ?,
                    announcements_ingested = ?,
                    message = ?,
                    error = ?
                WHERE run_id = ?
                """,
                status,
                completedAt,
                symbolsChecked,
                announcementsIngested,
                message,
                error,
                runId
        );
    }

    public Optional<SignalIngestionRun> latest(String sourceType) {
        return jdbcTemplate.query("""
                SELECT run_id, source_type, trigger_type, status, started_at, completed_at,
                       symbols_checked, announcements_ingested, message, error
                FROM signal_ingestion_runs
                WHERE source_type = ?
                ORDER BY started_at DESC
                LIMIT 1
                """, (resultSet, rowNumber) -> map(resultSet), sourceType).stream().findFirst();
    }

    public List<SignalIngestionRun> recent(String sourceType, int limit) {
        return jdbcTemplate.query("""
                SELECT run_id, source_type, trigger_type, status, started_at, completed_at,
                       symbols_checked, announcements_ingested, message, error
                FROM signal_ingestion_runs
                WHERE source_type = ?
                ORDER BY started_at DESC
                LIMIT ?
                """, (resultSet, rowNumber) -> map(resultSet), sourceType, Math.max(1, limit));
    }

    private SignalIngestionRun map(ResultSet resultSet) throws SQLException {
        return new SignalIngestionRun(
                resultSet.getString("run_id"),
                resultSet.getString("source_type"),
                resultSet.getString("trigger_type"),
                resultSet.getString("status"),
                resultSet.getObject("started_at", OffsetDateTime.class),
                resultSet.getObject("completed_at", OffsetDateTime.class),
                resultSet.getInt("symbols_checked"),
                resultSet.getInt("announcements_ingested"),
                resultSet.getString("message"),
                resultSet.getString("error")
        );
    }
}
