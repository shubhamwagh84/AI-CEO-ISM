package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import com.aiceo.ism.signals.SourceItem;

public record AgentSummary(
        String agentName,
        String signal,
        int score,
        String sourceStatus,
        String summary,
        List<String> evidence,
        List<String> warnings,
        List<SourceItem> sourceItems,
        OffsetDateTime lastUpdated
) {
    public AgentSummary {
        evidence = evidence == null ? List.of() : evidence;
        warnings = warnings == null ? List.of() : warnings;
        sourceItems = sourceItems == null ? List.of() : sourceItems;
    }

    public AgentSummary(
            String agentName,
            String signal,
            int score,
            String sourceStatus,
            String summary,
            List<String> evidence,
            List<String> warnings,
            OffsetDateTime lastUpdated
    ) {
        this(agentName, signal, score, sourceStatus, summary, evidence, warnings, List.of(), lastUpdated);
    }
}
