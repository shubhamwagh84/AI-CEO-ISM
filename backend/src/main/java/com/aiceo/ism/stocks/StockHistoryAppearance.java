package com.aiceo.ism.stocks;

import java.time.OffsetDateTime;

public record StockHistoryAppearance(
        String scanId,
        OffsetDateTime scanTime,
        String command,
        int rank,
        String symbol,
        String companyName,
        String sector,
        String action,
        double currentPrice,
        int confidence,
        String riskLevel,
        String qaStatus,
        String reason
) {
}
