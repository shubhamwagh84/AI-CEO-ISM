package com.aiceo.ism.scan;

import java.time.OffsetDateTime;

public record ScanHistoryItem(
        String scanId,
        String command,
        int resultLimit,
        int resultCount,
        int stocksScanned,
        String dataProvider,
        String marketBias,
        String riskEnvironment,
        int buyCount,
        int sellCount,
        int watchCount,
        int avoidCount,
        OffsetDateTime lastUpdated
) {
    public static ScanHistoryItem from(ScanResult result) {
        int buyCount = countAction(result, "BUY");
        int sellCount = countAction(result, "SELL");
        int watchCount = countAction(result, "WATCH");
        int avoidCount = countAction(result, "AVOID");

        return new ScanHistoryItem(
                result.scanId(),
                result.metadata().command(),
                result.metadata().resultLimit(),
                result.opportunities().size(),
                result.stocksScanned(),
                result.dataProvider(),
                result.marketContext() == null ? "-" : result.marketContext().marketBias(),
                result.marketContext() == null ? "-" : result.marketContext().riskEnvironment(),
                buyCount,
                sellCount,
                watchCount,
                avoidCount,
                result.lastUpdated()
        );
    }

    private static int countAction(ScanResult result, String action) {
        return (int) result.opportunities().stream()
                .filter(item -> item.action().equals(action))
                .count();
    }
}
