package com.aiceo.ism.market;

import java.time.OffsetDateTime;

public record ZerodhaInstrument(
        String exchange,
        String tradingsymbol,
        long instrumentToken,
        String exchangeToken,
        String name,
        double lastPrice,
        String expiry,
        double strike,
        double tickSize,
        int lotSize,
        String instrumentType,
        String segment,
        OffsetDateTime syncedAt
) {
}
