package com.aiceo.ism.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.market.MarketContext;

class CeoSummaryServiceTest {
    @Test
    void explainsMarketRankingAndNewAgentEvidence() {
        OffsetDateTime now = OffsetDateTime.now();
        List<AgentSummary> agents = List.of(
                new AgentSummary("Sector Rotation Agent", "Sector Leader", 8, "live", "", List.of(), List.of(), now),
                new AgentSummary("Institutional Flow Agent", "Bullish Institutional Flow", 8, "configured", "", List.of(), List.of(), now),
                new AgentSummary("Options Data Agent", "Bullish Options Support", 8, "live-external", "", List.of(), List.of(), now));
        StockOpportunity item = new StockOpportunity(1, "INFY", "Infosys", "IT", "NSE", "BUY", 100, 100, 102, 104,
                98, 2, "Small", "Medium", 82, "strong evidence", "Approved", "live", List.of(), List.of(), now, agents);
        MarketContext market = new MarketContext("Bullish", "Medium", "BUY", 1.0, 0.5, 14, "Positive",
                30, 20, 0, List.of("IT"), List.of("Banking"), "live", now);
        ScanResult result = new ScanResult("id", "completed", ScanMetadata.intraday("top 1", 1), 50, "zerodha",
                market, List.of(item), now, List.of(), List.of(), null, "disclaimer");

        String summary = new CeoSummaryService().summarize(result);

        assertThat(summary).contains("IT", "INFY BUY", "QA-approved", "Bullish Institutional Flow", "Bullish Options Support");
    }
}
