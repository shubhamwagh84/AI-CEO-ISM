package com.aiceo.ism.scan;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.stocks.Stock;

public record DynamicUniverseCandidate(
        Stock stock,
        IntradaySnapshot snapshot,
        double score,
        String preferredAction,
        double buyScore,
        double sellScore,
        double movePercent,
        double rangePercent,
        String reason
) {
}
