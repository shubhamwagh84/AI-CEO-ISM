package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record OiTrendAiResponse(
        String symbol,
        String verdict,
        String opportunity,
        String summary,
        List<String> reasons,
        List<String> risks,
        int confidence,
        String sourceStatus,
        OffsetDateTime generatedAt
) {
}
