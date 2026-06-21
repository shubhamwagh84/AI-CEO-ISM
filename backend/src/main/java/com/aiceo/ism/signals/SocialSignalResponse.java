package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record SocialSignalResponse(
        String symbol,
        String sourceStatus,
        String sentiment,
        String hypeLevel,
        boolean cautionFlag,
        String summary,
        String freshness,
        OffsetDateTime lastUpdated,
        List<SourceItem> items
) {
}
