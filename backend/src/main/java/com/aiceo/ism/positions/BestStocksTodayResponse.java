package com.aiceo.ism.positions;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record BestStocksTodayResponse(
        LocalDate tradingDay,
        OffsetDateTime generatedAt,
        OffsetDateTime latestSnapshotAt,
        int snapshotCount,
        int stockCount,
        String sourceStatus,
        String summary,
        List<BestStockTodayItem> rows
) {
}
