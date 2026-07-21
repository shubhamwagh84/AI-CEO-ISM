package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record MarketNewsItem(
        String id,
        String provider,
        String symbol,
        String companyName,
        String sector,
        String title,
        String summary,
        String sourceName,
        String sourceUrl,
        OffsetDateTime publishedAt,
        OffsetDateTime collectedAt,
        String freshness,
        String sentiment,
        String newsType,
        String newsTypeLabel,
        String impact,
        int importance,
        String rawJson
) {
}
