package com.aiceo.ism.agents;

import java.util.List;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;

public record IntradayAgentContext(
        MarketContext marketContext,
        IntradaySnapshot snapshot,
        int candidateIndex,
        String action,
        int technicalScore,
        int volumeScore,
        int riskScore,
        String qaStatus,
        String marketSourceStatus,
        String snapshotSourceStatus,
        List<AgentSummary> priorAgentSummaries
) {
    public IntradayAgentContext {
        priorAgentSummaries = priorAgentSummaries == null ? List.of() : List.copyOf(priorAgentSummaries);
    }

    public IntradayAgentContext(
            MarketContext marketContext,
            IntradaySnapshot snapshot,
            int candidateIndex,
            String action,
            int technicalScore,
            int volumeScore,
            int riskScore,
            String qaStatus,
            String marketSourceStatus,
            String snapshotSourceStatus
    ) {
        this(
                marketContext,
                snapshot,
                candidateIndex,
                action,
                technicalScore,
                volumeScore,
                riskScore,
                qaStatus,
                marketSourceStatus,
                snapshotSourceStatus,
                List.of()
        );
    }

    public IntradayAgentContext withPriorAgentSummaries(List<AgentSummary> priorAgentSummaries) {
        return new IntradayAgentContext(
                marketContext,
                snapshot,
                candidateIndex,
                action,
                technicalScore,
                volumeScore,
                riskScore,
                qaStatus,
                marketSourceStatus,
                snapshotSourceStatus,
                priorAgentSummaries
        );
    }
}
