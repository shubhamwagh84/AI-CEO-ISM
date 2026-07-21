package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record StockNewsAiBrief(
        String symbol,
        String companyName,
        String sector,
        int sourceCount,
        List<String> sourceNames,
        List<String> bulletSummary,
        List<String> positiveBulletSummary,
        List<String> negativeBulletSummary,
        String whyPriceCanFallToday,
        String whyPriceCanGainToday,
        String previousTradingDayMove,
        String previousTradingDayReason,
        String prediction,
        String finalSummary,
        String shortHeadline,
        int confidence,
        OffsetDateTime latestPublishedAt,
        String sourceStatus,
        List<String> sourceUrls
) {
}
