package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record DailyNewsResponse(
        String sourceName,
        String sourceUrl,
        String sourceStatus,
        String message,
        OffsetDateTime fetchedAt,
        int totalCount,
        int historyCount,
        List<DailyNewsItem> items
) {
}
