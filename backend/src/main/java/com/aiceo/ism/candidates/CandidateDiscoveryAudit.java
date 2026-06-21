package com.aiceo.ism.candidates;

public record CandidateDiscoveryAudit(
        String collectorName,
        String sourceType,
        int stocksAvailable,
        int stocksChecked,
        int promotedCount,
        boolean capped,
        String sourceStatus,
        String message
) {
}
