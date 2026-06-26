package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.List;

import com.aiceo.ism.agents.AgentSummary;

public record StockOpportunity(
        int rank,
        String symbol,
        String companyName,
        String sector,
        String exchange,
        String action,
        double currentPrice,
        double entryPrice,
        double target1,
        double target2,
        double stopLoss,
        double riskRewardRatio,
        String positionSizeSuggestion,
        String riskLevel,
        int confidence,
        String reason,
        String qaStatus,
        String sourceStatus,
        List<String> candidateSources,
        List<String> candidateReasons,
        OffsetDateTime lastUpdated,
        List<AgentSummary> agentSummaries
) {
    public StockOpportunity {
        exchange = exchange == null || exchange.isBlank() ? "NSE" : exchange.trim().toUpperCase();
    }
}
