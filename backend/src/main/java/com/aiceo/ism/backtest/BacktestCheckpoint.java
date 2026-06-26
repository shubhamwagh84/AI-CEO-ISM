package com.aiceo.ism.backtest;

import java.time.OffsetDateTime;

public record BacktestCheckpoint(
        String label,
        String status,
        Double price,
        Double returnPercent,
        OffsetDateTime checkedAt
) {
}
