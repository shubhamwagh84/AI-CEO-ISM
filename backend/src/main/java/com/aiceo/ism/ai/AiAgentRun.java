package com.aiceo.ism.ai;

import java.time.OffsetDateTime;

public record AiAgentRun(
        long id,
        String scanId,
        String symbol,
        String agentName,
        String provider,
        String model,
        String status,
        String promptVersion,
        String inputSummary,
        String outputSummary,
        String errorMessage,
        OffsetDateTime createdAt
) {
}
