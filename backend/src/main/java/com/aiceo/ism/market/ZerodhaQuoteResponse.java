package com.aiceo.ism.market;

import java.time.OffsetDateTime;
import java.util.List;

public record ZerodhaQuoteResponse(
        String provider,
        String exchange,
        String symbol,
        String instrumentKey,
        Long instrumentToken,
        String status,
        String message,
        String sourceStatus,
        Double lastPrice,
        Double open,
        Double high,
        Double low,
        Double close,
        Long volume,
        Long lastQuantity,
        Double averagePrice,
        Long buyQuantity,
        Long sellQuantity,
        Double netChange,
        Double lowerCircuitLimit,
        Double upperCircuitLimit,
        Long openInterest,
        Long openInterestDayHigh,
        Long openInterestDayLow,
        OffsetDateTime timestamp,
        OffsetDateTime lastTradeTime,
        List<DepthLevel> depthBuy,
        List<DepthLevel> depthSell
) {
    public ZerodhaQuoteResponse {
        depthBuy = depthBuy == null ? List.of() : List.copyOf(depthBuy);
        depthSell = depthSell == null ? List.of() : List.copyOf(depthSell);
    }

    public record DepthLevel(
            Double price,
            Long quantity,
            Long orders
    ) {
    }
}
