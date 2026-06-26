package com.aiceo.ism.backtest;

import java.time.OffsetDateTime;
import java.util.List;

public record OpportunityBacktestItem(
        String scanId,
        String symbol,
        String action,
        int recommendationRank,
        OffsetDateTime recommendedAt,
        double entryPrice,
        double target1,
        double target2,
        double stopLoss,
        double recommendationPrice,
        int confidence,
        String qaStatus,
        String status,
        List<BacktestCheckpoint> checkpoints,
        Double highestPrice,
        Double lowestPrice,
        Double maxFavorablePercent,
        Double maxAdversePercent,
        String outcome,
        OffsetDateTime updatedAt,
        String lastError
) {
}
