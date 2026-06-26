package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record OptionsData(
        String symbol,
        boolean fnoApplicable,
        String sourceStatus,
        Double putCallRatio,
        Double maxPain,
        Double callWritingStrike,
        Double putWritingStrike,
        Double supportStrike,
        Double resistanceStrike,
        Double callOiChangePercent,
        Double putOiChangePercent,
        boolean unusualActivity,
        List<String> evidence,
        List<String> warnings,
        OffsetDateTime lastUpdated
) {
    public OptionsData {
        sourceStatus = sourceStatus == null || sourceStatus.isBlank() ? "unavailable" : sourceStatus;
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        lastUpdated = lastUpdated == null ? OffsetDateTime.now() : lastUpdated;
    }

    public boolean hasEvidence() {
        return putCallRatio != null || maxPain != null || callWritingStrike != null
                || putWritingStrike != null || supportStrike != null || resistanceStrike != null
                || callOiChangePercent != null || putOiChangePercent != null || unusualActivity;
    }
}
