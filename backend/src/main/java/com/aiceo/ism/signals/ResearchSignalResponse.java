package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record ResearchSignalResponse(
        String symbol,
        String sourceStatus,
        String researchBias,
        String summary,
        String freshness,
        OffsetDateTime lastUpdated,
        List<SourceItem> items
) {
}
