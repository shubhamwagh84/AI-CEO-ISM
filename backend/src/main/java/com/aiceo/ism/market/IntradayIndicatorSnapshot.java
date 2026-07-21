package com.aiceo.ism.market;

public record IntradayIndicatorSnapshot(
        long currentCandleVolume,
        long averageCandleVolume,
        double relativeVolume,
        double vwap,
        double ema9,
        double ema20,
        double rsi,
        double atr,
        double openingRangeHigh,
        double openingRangeLow
) {
}
