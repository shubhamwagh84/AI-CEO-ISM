package com.aiceo.ism.marketdepth;

import java.math.BigDecimal;

public record MarketDepthSummary(
        int levels,
        long totalQuantity,
        long totalOrders,
        BigDecimal totalValue
) {
    static MarketDepthSummary empty() {
        return new MarketDepthSummary(0, 0, 0, BigDecimal.ZERO);
    }
}
