package com.aiceo.ism.scan;

public record ScanOrchestrationStep(
        int orderIndex,
        String agentName,
        String status,
        String summary
) {
}
