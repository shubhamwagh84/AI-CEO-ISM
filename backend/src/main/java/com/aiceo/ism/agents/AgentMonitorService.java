package com.aiceo.ism.agents;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class AgentMonitorService {
    private static final List<String> INTRADAY_AGENT_NAMES = List.of(
            "Market Context Agent",
            "Technical Analysis Agent",
            "Volume & Liquidity Agent",
            "Risk Management Agent",
            "Sector Rotation Agent",
            "Catalyst Agent",
            "Options Data Agent",
            "QA / Validation Agent",
            "Confidence Engine"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public AgentMonitorService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public List<AgentMonitorItem> summary() {
        List<AgentMonitorItem> items = new ArrayList<>();
        items.add(ceoAgentSummary());
        items.add(dynamicUniverseSummary());

        Map<String, AgentMonitorItem> persistedAgents = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT
                    oa.agent_name,
                    COUNT(*) AS total_outputs,
                    COUNT(DISTINCT oa.symbol) AS related_stock_count,
                    AVG(oa.score) AS average_score,
                    SUM(CASE WHEN oa.warnings_json <> '[]' THEN 1 ELSE 0 END) AS warning_count,
                    (
                        SELECT oa_latest.signal
                        FROM opportunity_agents oa_latest
                        WHERE oa_latest.agent_name = oa.agent_name
                        ORDER BY oa_latest.last_updated DESC, oa_latest.id DESC
                        LIMIT 1
                    ) AS latest_signal,
                    (
                        SELECT oa_latest.source_status
                        FROM opportunity_agents oa_latest
                        WHERE oa_latest.agent_name = oa.agent_name
                        ORDER BY oa_latest.last_updated DESC, oa_latest.id DESC
                        LIMIT 1
                    ) AS latest_source_status,
                    (
                        SELECT oa_latest.summary
                        FROM opportunity_agents oa_latest
                        WHERE oa_latest.agent_name = oa.agent_name
                        ORDER BY oa_latest.last_updated DESC, oa_latest.id DESC
                        LIMIT 1
                    ) AS latest_summary,
                    (
                        SELECT oa_latest.last_updated
                        FROM opportunity_agents oa_latest
                        WHERE oa_latest.agent_name = oa.agent_name
                        ORDER BY oa_latest.last_updated DESC, oa_latest.id DESC
                        LIMIT 1
                    ) AS latest_run_time
                FROM opportunity_agents oa
                GROUP BY oa.agent_name
                """, (RowCallbackHandler) resultSet -> persistedAgents.put(
                resultSet.getString("agent_name"),
                mapAgentRow(resultSet)
        ));

        for (String agentName : INTRADAY_AGENT_NAMES) {
            items.add(persistedAgents.getOrDefault(agentName, idleAgent(agentName)));
        }

        return items;
    }

    private AgentMonitorItem ceoAgentSummary() {
        List<AgentMonitorItem> rows = jdbcTemplate.query("""
                SELECT
                    command,
                    result_count,
                    data_provider,
                    market_bias,
                    last_updated,
                    (buy_count + sell_count + watch_count + avoid_count) AS total_outputs
                FROM scan_runs
                ORDER BY last_updated DESC
                LIMIT 1
                """, (resultSet, rowNumber) -> new AgentMonitorItem(
                "CEO Agent",
                "working",
                resultSet.getString("data_provider"),
                resultSet.getObject("last_updated", OffsetDateTime.class),
                0,
                resultSet.getString("market_bias"),
                "Latest command ranked " + resultSet.getInt("result_count")
                        + " opportunities: " + resultSet.getString("command"),
                resultSet.getInt("result_count"),
                resultSet.getInt("total_outputs"),
                0
        ));

        return rows.isEmpty()
                ? new AgentMonitorItem("CEO Agent", "idle", "unavailable", null, 0, "-", "No scan has been run yet.", 0, 0, 0)
                : rows.get(0);
    }

    private AgentMonitorItem dynamicUniverseSummary() {
        List<AgentMonitorItem> rows = jdbcTemplate.query("""
                SELECT scan_json, data_provider, last_updated, stocks_scanned
                FROM scan_runs
                ORDER BY last_updated DESC
                LIMIT 1
                """, (resultSet, rowNumber) -> {
            String status = "unavailable";
            String summary = "Run an intraday scan to generate this agent output.";
            try {
                JsonNode root = objectMapper.readTree(resultSet.getString("scan_json"));
                for (JsonNode step : root.path("orchestrationSteps")) {
                    if ("Dynamic Universe Agent".equalsIgnoreCase(step.path("agentName").asText())) {
                        status = step.path("status").asText("unavailable");
                        summary = step.path("summary").asText(summary);
                        break;
                    }
                }
            } catch (Exception ignored) {
                status = "unavailable";
                summary = "Dynamic universe status could not be read from the latest scan.";
            }
            return new AgentMonitorItem(
                    "Dynamic Universe Agent",
                    "unavailable".equalsIgnoreCase(status) ? "idle" : "working",
                    status,
                    resultSet.getObject("last_updated", OffsetDateTime.class),
                    0,
                    status,
                    summary,
                    resultSet.getInt("stocks_scanned"),
                    resultSet.getInt("stocks_scanned"),
                    0
            );
        });

        return rows.isEmpty()
                ? new AgentMonitorItem("Dynamic Universe Agent", "idle", "unavailable", null, 0, "-", "No scan has been run yet.", 0, 0, 0)
                : rows.get(0);
    }

    private AgentMonitorItem mapAgentRow(ResultSet resultSet) throws SQLException {
        String sourceStatus = resultSet.getString("latest_source_status");
        return new AgentMonitorItem(
                resultSet.getString("agent_name"),
                sourceStatus == null ? "idle" : "working",
                sourceStatus == null ? "unavailable" : sourceStatus,
                resultSet.getObject("latest_run_time", OffsetDateTime.class),
                roundOneDecimal(resultSet.getDouble("average_score")),
                resultSet.getString("latest_signal"),
                resultSet.getString("latest_summary"),
                resultSet.getInt("related_stock_count"),
                resultSet.getInt("total_outputs"),
                resultSet.getInt("warning_count")
        );
    }

    private AgentMonitorItem idleAgent(String agentName) {
        return new AgentMonitorItem(agentName, "idle", "unavailable", null, 0, "-", "Run an intraday scan to generate this agent output.", 0, 0, 0);
    }

    private double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
