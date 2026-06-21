package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record SourceItem(
        String title,
        String sourceName,
        String sourceUrl,
        OffsetDateTime publishedAt,
        String sourceStatus,
        String freshness,
        String summary
) {
}
