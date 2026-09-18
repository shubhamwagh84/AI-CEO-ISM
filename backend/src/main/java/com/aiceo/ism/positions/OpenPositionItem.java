package com.aiceo.ism.positions;

import java.time.OffsetDateTime;
import java.util.List;

import com.aiceo.ism.market.BullishProbabilityCalculator;

public record OpenPositionItem(
        long id,
        String scanId,
        String symbol,
        String companyName,
        String sector,
        String exchange,
        String side,
        String status,
        int quantity,
        String originAction,
        int originRank,
        int originConfidence,
        double entryPrice,
        double target1,
        double target2,
        double stopLoss,
        Double currentPrice,
        Double pnlPercent,
        String suggestionAction,
        String suggestionStrength,
        String suggestionSummary,
        List<String> reviewEvidence,
        List<String> reviewWarnings,
        String sourceStatus,
        int reviewCount,
        OffsetDateTime openedAt,
        OffsetDateTime lastReviewedAt,
        OffsetDateTime nextReviewAt,
        OffsetDateTime closedAt,
        String lastError,
        BullishProbabilityCalculator.Result bullishProbability,
        PositionIntradayHealth intradayHealth,
        PositionDailyVolumeProfile dailyVolumeProfile
) {
    public OpenPositionItem {
        exchange = exchange == null || exchange.isBlank() ? "NSE" : exchange.trim().toUpperCase();
        reviewEvidence = reviewEvidence == null ? List.of() : List.copyOf(reviewEvidence);
        reviewWarnings = reviewWarnings == null ? List.of() : List.copyOf(reviewWarnings);
    }
}
