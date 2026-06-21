package com.aiceo.ism.ai;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AiAgentRunRepository {
    private final JdbcTemplate jdbcTemplate;

    public AiAgentRunRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void save(
            String scanId,
            String symbol,
            String agentName,
            String provider,
            String model,
            String status,
            String promptVersion,
            String inputSummary,
            String outputSummary,
            String errorMessage
    ) {
        jdbcTemplate.update("""
                INSERT INTO ai_agent_runs (
                    scan_id, symbol, agent_name, provider, model, status,
                    prompt_version, input_summary, output_summary, error_message, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                blankToNull(scanId),
                blankToNull(symbol),
                agentName,
                provider,
                model,
                status,
                promptVersion,
                truncate(inputSummary, 3000),
                truncate(outputSummary, 3000),
                truncate(errorMessage, 3000),
                OffsetDateTime.now()
        );
    }

    public List<AiAgentRun> recent(int limit) {
        return jdbcTemplate.query("""
                SELECT * FROM ai_agent_runs
                ORDER BY created_at DESC
                LIMIT ?
                """, (resultSet, rowNumber) -> mapRun(resultSet), Math.max(1, Math.min(100, limit)));
    }

    public List<AiAgentRun> byScan(String scanId) {
        return jdbcTemplate.query("""
                SELECT * FROM ai_agent_runs
                WHERE scan_id = ?
                ORDER BY created_at DESC
                """, (resultSet, rowNumber) -> mapRun(resultSet), scanId);
    }

    public List<AiAgentRun> bySymbol(String symbol) {
        return jdbcTemplate.query("""
                SELECT * FROM ai_agent_runs
                WHERE UPPER(symbol) = UPPER(?)
                ORDER BY created_at DESC
                LIMIT 50
                """, (resultSet, rowNumber) -> mapRun(resultSet), symbol);
    }

    private AiAgentRun mapRun(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new AiAgentRun(
                resultSet.getLong("id"),
                resultSet.getString("scan_id"),
                resultSet.getString("symbol"),
                resultSet.getString("agent_name"),
                resultSet.getString("provider"),
                resultSet.getString("model"),
                resultSet.getString("status"),
                resultSet.getString("prompt_version"),
                resultSet.getString("input_summary"),
                resultSet.getString("output_summary"),
                resultSet.getString("error_message"),
                resultSet.getObject("created_at", OffsetDateTime.class)
        );
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
