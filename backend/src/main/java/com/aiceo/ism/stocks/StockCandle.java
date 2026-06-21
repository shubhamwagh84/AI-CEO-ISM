package com.aiceo.ism.stocks;

import java.time.OffsetDateTime;

public record StockCandle(
        OffsetDateTime time,
        double open,
        double high,
        double low,
        double close,
        long volume
) {
}
