package com.aiceo.ism.marketmovers;

import java.time.LocalDate;
import java.util.List;

public record MarketMoverRankHistoryResponse(
        String category,
        String label,
        String symbol,
        String companyName,
        LocalDate tradingDay,
        int totalObservations,
        List<MarketMoverRankHistoryItem> items
) {
}
