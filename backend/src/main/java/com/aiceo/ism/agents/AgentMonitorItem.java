package com.aiceo.ism.agents;

import java.time.OffsetDateTime;

public record AgentMonitorItem(
        String agentName,
        String status,
        String sourceStatus,
        OffsetDateTime latestRunTime,
        double averageScore,
        String latestSignal,
        String latestSummary,
        int relatedStockCount,
        int totalOutputs,
        int warningCount
) {
}
