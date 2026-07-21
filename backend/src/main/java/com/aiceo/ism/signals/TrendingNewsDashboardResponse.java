package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record TrendingNewsDashboardResponse(
        OffsetDateTime generatedAt,
        String sourceStatus,
        String summary,
        int uniqueSymbolCount,
        List<String> symbols,
        List<TrendingNewsSourceGroup> sourceGroups,
        List<StockNewsAiBrief> aiBriefs,
        NewsDashboardResponse dashboard,
        MarketNewsRecommendationResponse recommendations
) {
}
