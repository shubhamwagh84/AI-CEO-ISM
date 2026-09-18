package com.aiceo.ism.marketdepth;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record MarketDepthResponse(
        String provider,
        String status,
        String message,
        boolean configured,
        String exchange,
        String symbol,
        String companyName,
        String securityId,
        OffsetDateTime connectedAt,
        OffsetDateTime lastUpdated,
        boolean stale,
        BigDecimal imbalancePercent,
        MarketDepthSummary buySummary,
        MarketDepthSummary sellSummary,
        List<MarketDepthLevel> bids,
        List<MarketDepthLevel> asks
) {
}
