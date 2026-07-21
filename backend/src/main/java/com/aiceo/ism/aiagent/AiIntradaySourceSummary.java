package com.aiceo.ism.aiagent;

import java.time.OffsetDateTime;

public record AiIntradaySourceSummary(
        String source,
        String status,
        int itemCount,
        OffsetDateTime updatedAt,
        String note
) {
}
