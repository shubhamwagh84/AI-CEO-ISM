package com.aiceo.ism.scan;

import java.time.OffsetDateTime;

public record ScreenerJobStatus(
        String jobId,
        String status,
        String message,
        int progressPercent,
        int resultLimit,
        ScreenerResult result,
        String error,
        OffsetDateTime createdAt,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt
) {
    public static ScreenerJobStatus queued(String jobId, ScanRequest request, OffsetDateTime now) {
        return new ScreenerJobStatus(
                jobId,
                "queued",
                "Stock Finder is queued.",
                0,
                request.normalizedLimit(),
                null,
                null,
                now,
                null,
                null
        );
    }

    public ScreenerJobStatus running(ScanProgressUpdate update, OffsetDateTime startedAt) {
        return new ScreenerJobStatus(
                jobId,
                "running",
                update.message(),
                update.progressPercent(),
                resultLimit,
                null,
                null,
                createdAt,
                startedAt,
                null
        );
    }

    public ScreenerJobStatus completed(ScreenerResult completedResult, OffsetDateTime completedAt) {
        return new ScreenerJobStatus(
                jobId,
                "completed",
                "Stock Finder completed.",
                100,
                resultLimit,
                completedResult,
                null,
                createdAt,
                startedAt,
                completedAt
        );
    }

    public ScreenerJobStatus failed(Throwable error, OffsetDateTime completedAt) {
        return new ScreenerJobStatus(
                jobId,
                "failed",
                "Stock Finder failed.",
                progressPercent,
                resultLimit,
                null,
                error.getMessage(),
                createdAt,
                startedAt,
                completedAt
        );
    }
}
