package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record OiSpurtsResponse(
        String sourceName,
        String sourceUrl,
        String sourceStatus,
        String message,
        OffsetDateTime fetchedAt,
        String latestOiDate,
        String previousOiDate,
        List<OiSpurtItem> items
) {
}
