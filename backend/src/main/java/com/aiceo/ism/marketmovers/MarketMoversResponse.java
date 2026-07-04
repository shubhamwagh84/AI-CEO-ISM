package com.aiceo.ism.marketmovers;

import java.time.OffsetDateTime;
import java.util.List;

public record MarketMoversResponse(
        String sourceName,
        String sourceStatus,
        String message,
        OffsetDateTime fetchedAt,
        List<MarketMoverCategoryResult> categories
) {
}
