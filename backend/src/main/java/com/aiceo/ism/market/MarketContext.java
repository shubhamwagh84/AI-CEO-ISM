package com.aiceo.ism.market;

import java.time.OffsetDateTime;
import java.util.List;

public record MarketContext(
        String marketBias,
        String riskEnvironment,
        String preferredSide,
        double niftyChangePercent,
        double bankNiftyChangePercent,
        double indiaVix,
        String breadth,
        int advances,
        int declines,
        int unchanged,
        List<String> leadingSectors,
        List<String> laggingSectors,
        String sourceStatus,
        OffsetDateTime lastUpdated
) {
}
