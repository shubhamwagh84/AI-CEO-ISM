package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record DailyNewsItem(
        String pulseId,
        String title,
        String url,
        String description,
        String publisher,
        String publishedAtText,
        String ageText,
        OffsetDateTime publishedAt,
        OffsetDateTime firstSeenAt,
        OffsetDateTime lastSeenAt,
        String aiStatus
) {
}
