package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record SignalIngestionRun(
        String runId,
        String sourceType,
        String triggerType,
        String status,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt,
        int symbolsChecked,
        int announcementsIngested,
        String message,
        String error
) {
}
