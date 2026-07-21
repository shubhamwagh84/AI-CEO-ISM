package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record NewsDashboardResponse(
        OffsetDateTime generatedAt,
        String sourceStatus,
        String summary,
        int stocksChecked,
        int totalNewsCount,
        List<NewsTypeSummary> newsTypes,
        List<NewsStockChip> stocks,
        List<NewsDashboardSection> sections,
        List<NewsDashboardRow> rows
) {
    public record NewsTypeSummary(
            String code,
            String label,
            int count,
            String latestSymbol,
            String latestHeadline,
            OffsetDateTime latestPublishedAt
    ) {
    }

    public record NewsStockChip(
            String symbol,
            String companyName,
            String sector,
            int newsCount,
            String topSignal,
            int topConfidence,
            String latestHeadline
    ) {
    }

    public record NewsDashboardSection(
            String code,
            String label,
            String summary,
            List<NewsDashboardRow> rows
    ) {
    }

    public record NewsDashboardRow(
            String id,
            String symbol,
            String companyName,
            String sector,
            String headline,
            String sourceName,
            String sourceUrl,
            OffsetDateTime publishedAt,
            String freshness,
            String sourceStatus,
            String newsType,
            String newsTypeLabel,
            String impact,
            String signal,
            int confidence,
            String expertView,
            String summary,
            List<String> keyPoints,
            List<String> risks,
            String section
    ) {
    }
}
