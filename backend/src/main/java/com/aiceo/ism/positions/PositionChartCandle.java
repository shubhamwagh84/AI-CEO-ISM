package com.aiceo.ism.positions;

import java.time.OffsetDateTime;

public record PositionChartCandle(
        OffsetDateTime time,
        double open,
        double high,
        double low,
        double close,
        long volume
) {
}
