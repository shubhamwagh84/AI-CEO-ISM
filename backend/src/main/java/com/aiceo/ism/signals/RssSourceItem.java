package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record RssSourceItem(
        String title,
        String sourceName,
        String sourceUrl,
        OffsetDateTime publishedAt,
        String summary
) {
}
