package com.aiceo.ism.market;

import java.time.OffsetDateTime;

public record ZerodhaInstrumentSyncResponse(
        String status,
        String exchange,
        int syncedCount,
        String message,
        OffsetDateTime syncedAt
) {
}
