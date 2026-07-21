package com.aiceo.ism.scan;

public record ScreenerRow(
        String symbol,
        String companyName,
        String sector,
        String exchange,
        double currentPrice,
        double previousClose,
        double open,
        double high,
        double low,
        double vwap,
        double ema9,
        double ema20,
        double ema9Gap,
        double ema9GapPercent,
        double ema20Gap,
        double ema20GapPercent,
        double rsi,
        long volume,
        double relativeVolume
) {
}
