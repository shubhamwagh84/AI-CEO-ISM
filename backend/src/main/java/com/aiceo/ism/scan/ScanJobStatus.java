package com.aiceo.ism.scan;

import java.time.OffsetDateTime;

public record ScanJobStatus(
        String jobId,
        String status,
        String message,
        int progressPercent,
        String command,
        int resultLimit,
        String scanId,
        ScanResult result,
        String error,
        OffsetDateTime createdAt,
        OffsetDateTime startedAt,
        OffsetDateTime completedAt
) {
    public static ScanJobStatus queued(String jobId, ScanRequest request, OffsetDateTime now) {
        return new ScanJobStatus(
                jobId,
                "queued",
                "Scan is queued.",
                0,
                request.normalizedCommand(),
                request.normalizedLimit(),
                null,
                null,
                null,
                now,
                null,
                null
        );
    }

    public ScanJobStatus running(ScanProgressUpdate update, OffsetDateTime startedAt) {
        return new ScanJobStatus(
                jobId,
                "running",
                update.message(),
                update.progressPercent(),
                command,
                resultLimit,
                scanId,
                null,
                null,
                createdAt,
                startedAt,
                null
        );
    }

    public ScanJobStatus completed(ScanResult completedResult, OffsetDateTime completedAt) {
        return new ScanJobStatus(
                jobId,
                "completed",
                "Scan completed.",
                100,
                command,
                resultLimit,
                completedResult.scanId(),
                completedResult,
                null,
                createdAt,
                startedAt,
                completedAt
        );
    }

    public ScanJobStatus failed(Throwable error, OffsetDateTime completedAt) {
        return new ScanJobStatus(
                jobId,
                "failed",
                "Scan failed.",
                progressPercent,
                command,
                resultLimit,
                scanId,
                null,
                error.getMessage(),
                createdAt,
                startedAt,
                completedAt
        );
    }
}
