package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record MarketNewsRecommendationResponse(
        OffsetDateTime generatedAt,
        String sourceStatus,
        String summary,
        int newsItemsAnalyzed,
        List<MarketNewsRecommendation> rows
) {
}
