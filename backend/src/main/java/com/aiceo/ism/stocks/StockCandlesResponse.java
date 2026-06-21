package com.aiceo.ism.stocks;

import java.time.OffsetDateTime;
import java.util.List;

public record StockCandlesResponse(
        String symbol,
        String interval,
        String sourceStatus,
        OffsetDateTime lastUpdated,
        List<StockCandle> candles
) {
}
