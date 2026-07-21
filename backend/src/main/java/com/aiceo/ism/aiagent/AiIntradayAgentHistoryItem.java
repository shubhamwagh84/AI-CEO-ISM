package com.aiceo.ism.aiagent;

import java.time.OffsetDateTime;

public record AiIntradayAgentHistoryItem(
        Long id,
        OffsetDateTime savedAt,
        AiIntradayAgentResponse report
) {
}
