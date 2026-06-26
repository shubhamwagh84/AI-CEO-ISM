package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.backtest.BacktestTrackerService;
import com.aiceo.ism.signals.SourceItem;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class ScanPersistenceService {
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final BacktestTrackerService backtestTrackerService;

    public ScanPersistenceService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper, BacktestTrackerService backtestTrackerService) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.backtestTrackerService = backtestTrackerService;
    }

    @Transactional
    public void save(ScanResult result) {
        ScanHistoryItem summary = ScanHistoryItem.from(result);
        jdbcTemplate.update("""
                INSERT INTO scan_runs (
                    scan_id, command, result_limit, result_count, stocks_scanned, data_provider,
                    market_bias, risk_environment, buy_count, sell_count, watch_count, avoid_count,
                    last_updated, scan_json
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                result.scanId(),
                summary.command(),
                summary.resultLimit(),
                summary.resultCount(),
                summary.stocksScanned(),
                summary.dataProvider(),
                summary.marketBias(),
                summary.riskEnvironment(),
                summary.buyCount(),
                summary.sellCount(),
                summary.watchCount(),
                summary.avoidCount(),
                summary.lastUpdated(),
                toJson(result)
        );
        saveOpportunities(result);
        saveAgentSummaries(result);
        saveAgentSourceItems(result);
        backtestTrackerService.createPendingTrackers(result);
    }

    public Optional<ScanResult> latestResult() {
        return jdbcTemplate.query("""
                SELECT scan_json FROM scan_runs
                ORDER BY last_updated DESC
                LIMIT 1
                """, (resultSet, rowNumber) -> fromJson(resultSet.getString("scan_json")))
                .stream()
                .findFirst();
    }

    public List<ScanHistoryItem> history() {
        return jdbcTemplate.query("""
                SELECT scan_id, command, result_limit, result_count, stocks_scanned, data_provider,
                       market_bias, risk_environment, buy_count, sell_count, watch_count, avoid_count, last_updated
                FROM scan_runs
                WHERE last_updated >= ?
                ORDER BY last_updated DESC
                LIMIT 25
                """, (resultSet, rowNumber) -> new ScanHistoryItem(
                resultSet.getString("scan_id"),
                resultSet.getString("command"),
                resultSet.getInt("result_limit"),
                resultSet.getInt("result_count"),
                resultSet.getInt("stocks_scanned"),
                resultSet.getString("data_provider"),
                resultSet.getString("market_bias"),
                resultSet.getString("risk_environment"),
                resultSet.getInt("buy_count"),
                resultSet.getInt("sell_count"),
                resultSet.getInt("watch_count"),
                resultSet.getInt("avoid_count"),
                resultSet.getObject("last_updated", java.time.OffsetDateTime.class)
        ), OffsetDateTime.now().minusDays(7));
    }

    public Optional<ScanResult> findResult(String scanId) {
        return jdbcTemplate.query(
                "SELECT scan_json FROM scan_runs WHERE scan_id = ?",
                (resultSet, rowNumber) -> fromJson(resultSet.getString("scan_json")),
                scanId
        ).stream().findFirst();
    }

    public void deleteResult(String scanId) {
        jdbcTemplate.update("DELETE FROM scan_runs WHERE scan_id = ?", scanId);
    }

    private void saveOpportunities(ScanResult result) {
        for (StockOpportunity opportunity : result.opportunities()) {
            jdbcTemplate.update("""
                    INSERT INTO scan_opportunities (
                        scan_id, rank, symbol, company_name, sector, action,
                        current_price, entry_price, target1, target2, stop_loss, risk_reward_ratio,
                        position_size_suggestion, risk_level, confidence, reason, qa_status, source_status,
                        candidate_sources_json, candidate_reasons_json, last_updated
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    result.scanId(),
                    opportunity.rank(),
                    opportunity.symbol(),
                    opportunity.companyName(),
                    opportunity.sector(),
                    opportunity.action(),
                    opportunity.currentPrice(),
                    opportunity.entryPrice(),
                    opportunity.target1(),
                    opportunity.target2(),
                    opportunity.stopLoss(),
                    opportunity.riskRewardRatio(),
                    opportunity.positionSizeSuggestion(),
                    opportunity.riskLevel(),
                    opportunity.confidence(),
                    opportunity.reason(),
                    opportunity.qaStatus(),
                    opportunity.sourceStatus(),
                    toJson(opportunity.candidateSources()),
                    toJson(opportunity.candidateReasons()),
                    opportunity.lastUpdated()
            );
        }
    }

    private void saveAgentSummaries(ScanResult result) {
        for (StockOpportunity opportunity : result.opportunities()) {
            for (AgentSummary agent : opportunity.agentSummaries()) {
                jdbcTemplate.update("""
                        INSERT INTO opportunity_agents (
                            scan_id, symbol, agent_name, signal, score, source_status,
                            summary, evidence_json, warnings_json, last_updated
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """,
                        result.scanId(),
                        opportunity.symbol(),
                        agent.agentName(),
                        agent.signal(),
                        agent.score(),
                        agent.sourceStatus(),
                        agent.summary(),
                        toJson(agent.evidence()),
                        toJson(agent.warnings()),
                        agent.lastUpdated()
                );
            }
        }
    }

    private void saveAgentSourceItems(ScanResult result) {
        OffsetDateTime createdAt = OffsetDateTime.now();
        for (StockOpportunity opportunity : result.opportunities()) {
            for (AgentSummary agent : opportunity.agentSummaries()) {
                for (SourceItem sourceItem : agent.sourceItems()) {
                    jdbcTemplate.update("""
                            INSERT INTO opportunity_agent_sources (
                                scan_id, symbol, agent_name, title, source_name, source_url,
                                published_at, source_status, freshness, summary, created_at
                            )
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                            result.scanId(),
                            opportunity.symbol(),
                            agent.agentName(),
                            sourceItem.title(),
                            sourceItem.sourceName(),
                            sourceItem.sourceUrl(),
                            sourceItem.publishedAt(),
                            sourceItem.sourceStatus(),
                            sourceItem.freshness(),
                            sourceItem.summary(),
                            createdAt
                    );
                }
            }
        }
    }

    private String toJson(ScanResult result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to save scan result", exception);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to save scan detail", exception);
        }
    }

    private ScanResult fromJson(String json) {
        try {
            return objectMapper.readValue(json, ScanResult.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to load scan result", exception);
        }
    }
}
