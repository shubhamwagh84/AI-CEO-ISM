package com.aiceo.ism.scan;

public record ScanProgressUpdate(
        int progressPercent,
        String message
) {
    public ScanProgressUpdate {
        progressPercent = Math.max(0, Math.min(100, progressPercent));
        message = message == null || message.isBlank() ? "Scan is running." : message;
    }
}
