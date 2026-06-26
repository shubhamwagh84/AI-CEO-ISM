package com.aiceo.ism.scan;

public record ScanUniverseStock(
        String symbol,
        String companyName,
        String direction,
        String changePercent,
        String sourceName,
        String exchange,
        String exchangeSymbol,
        String zerodhaSymbol,
        String status,
        String detail
) {
}
