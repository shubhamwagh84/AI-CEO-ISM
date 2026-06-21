package com.aiceo.ism.scan;

public record ScanCommandIntent(
        String normalizedCommand,
        String scanType,
        int limit,
        String riskPreference,
        String explanation,
        boolean aiEnhanced
) {
}
