package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record DailyNewsAiAnalysis(
        String pulseId,
        String status,
        String provider,
        String model,
        String promptVersion,
        boolean marketRelevant,
        String relevanceCategory,
        String relevanceReason,
        int positivePercent,
        int negativePercent,
        int neutralPercent,
        String sentimentLabel,
        String marketImpact,
        String summary,
        String tradingView,
        String pastSimilarNewsView,
        List<DailyNewsImpactedStock> impactedStocks,
        List<String> keyDrivers,
        List<String> risks,
        List<DailyNewsSimilarEvent> similarPastEvents,
        int confidence,
        boolean articleTextAvailable,
        String errorMessage,
        OffsetDateTime requestedAt,
        OffsetDateTime completedAt
) {
}
