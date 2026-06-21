package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record NewsSignalResponse(
        String symbol,
        String sourceStatus,
        String sentiment,
        String summary,
        String freshness,
        OffsetDateTime lastUpdated,
        List<SourceItem> items
) {
}
