package com.aiceo.ism.market;

public record IntradaySnapshot(
        String symbol,
        double currentPrice,
        double open,
        double high,
        double low,
        double previousClose,
        long volume,
        long averageVolume,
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
