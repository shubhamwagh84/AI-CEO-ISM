package com.aiceo.ism.market;

import java.time.OffsetDateTime;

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
        Long openInterest,
        Long openInterestDayHigh,
        Long openInterestDayLow,
        OffsetDateTime timestamp
) {
}
