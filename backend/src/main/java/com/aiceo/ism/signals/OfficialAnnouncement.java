package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record OfficialAnnouncement(
        String id,
        String symbol,
        String title,
        String sourceName,
        String sourceUrl,
        OffsetDateTime publishedAt,
        String category,
        String summary,
        String sourceStatus,
        String freshness,
        OffsetDateTime ingestedAt
) {
}
