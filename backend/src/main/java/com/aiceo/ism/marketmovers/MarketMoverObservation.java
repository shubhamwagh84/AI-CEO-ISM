package com.aiceo.ism.marketmovers;

import java.time.OffsetDateTime;

record MarketMoverObservation(
        String symbol,
        String companyName,
        int rank,
        double price,
        Double changePercent,
        Long volume,
        OffsetDateTime observedAt
) {
}
