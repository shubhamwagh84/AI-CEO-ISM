package com.aiceo.ism.stocks;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record StockHistoryResult(
        String symbol,
        String companyName,
        String sector,
        int appearances,
        String latestAction,
        int latestConfidence,
        double averageConfidence,
        int bestConfidence,
        Map<String, Integer> actionSplit,
        OffsetDateTime latestScanTime,
        List<StockHistoryAppearance> recentAppearances
) {
}
