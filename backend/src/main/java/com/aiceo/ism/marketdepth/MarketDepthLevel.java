package com.aiceo.ism.marketdepth;

import java.math.BigDecimal;

public record MarketDepthLevel(
        int position,
        BigDecimal price,
        long quantity,
        long orderCount,
        BigDecimal value
) {
}
