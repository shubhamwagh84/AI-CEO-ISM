package com.aiceo.ism.marketmovers;

import java.time.OffsetDateTime;
import java.util.List;

public record MarketMoverCategoryResult(
        String category,
        String label,
        String sourceName,
        String sourceUrl,
        String sourceStatus,
        String message,
        OffsetDateTime fetchedAt,
        List<MarketMoverItem> items
) {
}
