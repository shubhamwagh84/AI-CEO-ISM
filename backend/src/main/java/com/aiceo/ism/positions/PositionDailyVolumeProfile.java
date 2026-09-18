package com.aiceo.ism.positions;

import java.time.OffsetDateTime;

public record PositionDailyVolumeProfile(
        Long todayVolume,
        Long averageVolume5Day,
        Long averageVolume15Day,
        Long averageVolume30Day,
        Long averageVolume6Month,
        Long averageVolume1Year,
        Double relativeVolume5Day,
        Double relativeVolume15Day,
        Double relativeVolume30Day,
        Double relativeVolume6Month,
        Double relativeVolume1Year,
        Double dma5,
        Double dma10,
        Double dma20,
        Double dma50,
        Double dma100,
        Double dma200,
        Double distanceFromDma5Percent,
        Double distanceFromDma10Percent,
        Double distanceFromDma20Percent,
        Double distanceFromDma50Percent,
        Double distanceFromDma100Percent,
        Double distanceFromDma200Percent,
        int completedDailyCandles,
        int daysUsed5Day,
        int daysUsed15Day,
        int daysUsed30Day,
        int daysUsed6Month,
        int daysUsed1Year,
        OffsetDateTime capturedAt,
        String sourceStatus,
        String warning
) {
}
