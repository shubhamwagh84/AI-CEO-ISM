package com.aiceo.ism.positions;

import java.util.List;

public record PositionChartAnalysis(
        String trend,
        String prediction,
        String suggestedAction,
        int confidence,
        double vwap,
        double ema9,
        double ema20,
        double rsi,
        double openingRangeHigh,
        double openingRangeLow,
        PositionCandlePattern primaryPattern,
        List<PositionCandlePattern> candlePatterns,
        List<PositionPriceLevel> supportLevels,
        List<PositionPriceLevel> resistanceLevels,
        List<String> reasons
) {
}
