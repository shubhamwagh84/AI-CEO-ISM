package com.aiceo.ism.positions;

import java.time.OffsetDateTime;
import java.util.List;

public record PositionChartResponse(
        long positionId,
        String symbol,
        String exchange,
        String side,
        double entryPrice,
        double stopLoss,
        double target1,
        double target2,
        Double currentPrice,
        String sourceStatus,
        OffsetDateTime fetchedAt,
        List<PositionChartCandle> candles,
        PositionChartAnalysis analysis
) {
}
