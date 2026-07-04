package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record OptionsChainSnapshot(
        String symbol,
        String expiry,
        Double currentPrice,
        Double putCallRatio,
        Double maxPain,
        Double callWritingStrike,
        Double putWritingStrike,
        Double supportStrike,
        Double resistanceStrike,
        Double callOiChangePercent,
        Double putOiChangePercent,
        Boolean unusualActivity,
        String sourceStatus,
        List<String> evidence,
        List<String> warnings,
        OffsetDateTime fetchedAt
) {
    public OptionsChainSnapshot {
        sourceStatus = sourceStatus == null || sourceStatus.isBlank() ? "unavailable" : sourceStatus;
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        fetchedAt = fetchedAt == null ? OffsetDateTime.now() : fetchedAt;
    }

    public boolean hasLiveEvidence() {
        return sourceStatus.startsWith("live")
                && (putCallRatio != null || maxPain != null || callWritingStrike != null
                || putWritingStrike != null || supportStrike != null || resistanceStrike != null
                || Boolean.TRUE.equals(unusualActivity));
    }

    public boolean notApplicable() {
        return "not-applicable".equalsIgnoreCase(sourceStatus);
    }
}
