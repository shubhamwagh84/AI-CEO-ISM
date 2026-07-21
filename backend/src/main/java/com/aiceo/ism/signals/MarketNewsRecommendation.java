package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record MarketNewsRecommendation(
        String symbol,
        String companyName,
        String sector,
        String shortSummary,
        String newsType,
        String marketSentiment,
        String intradayImpact,
        String suggestedAction,
        int confidence,
        String aiReason,
        int sourceCount,
        OffsetDateTime latestPublishedAt,
        String sourceUrl
) {
}
