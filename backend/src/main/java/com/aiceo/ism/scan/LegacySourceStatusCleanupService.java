package com.aiceo.ism.scan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

@Service
public class LegacySourceStatusCleanupService {
    private final JdbcTemplate jdbcTemplate;

    public LegacySourceStatusCleanupService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    void cleanupLegacyGeneratedStatuses() {
        replaceStatus("scan_opportunities");
        replaceStatus("opportunity_agents");
        replaceStatus("opportunity_agent_sources");
        jdbcTemplate.update("""
                UPDATE scan_runs
                SET scan_json = REPLACE(REPLACE(scan_json, 'mock-fallback', 'unavailable'), 'mock', 'test-data')
                WHERE scan_json LIKE '%mock%'
                """);
    }

    private void replaceStatus(String tableName) {
        jdbcTemplate.update("UPDATE " + tableName + " SET source_status = 'unavailable' WHERE source_status = 'mock-fallback'");
        jdbcTemplate.update("UPDATE " + tableName + " SET source_status = 'test-data' WHERE source_status = 'mock'");
    }
}
