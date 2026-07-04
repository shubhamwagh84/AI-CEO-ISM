package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record InstitutionalDerivativeFlow(
        String symbol,
        String futuresSymbol,
        String expiry,
        Double currentFuturesPrice,
        Double previousFuturesClose,
        Long todayOpenInterest,
        Long openInterestDayHigh,
        Long openInterestDayLow,
        Long yesterdayOpenInterest,
        Long openInterestChange,
        Double openInterestChangePercent,
        Double priceChangePercent,
        String futuresBuildUp,
        String sourceStatus,
        List<String> evidence,
        List<String> warnings,
        OffsetDateTime fetchedAt
) {
    public InstitutionalDerivativeFlow {
        sourceStatus = sourceStatus == null || sourceStatus.isBlank() ? "unavailable" : sourceStatus;
        futuresBuildUp = futuresBuildUp == null ? "" : futuresBuildUp;
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        fetchedAt = fetchedAt == null ? OffsetDateTime.now() : fetchedAt;
    }

    public boolean hasLiveEvidence() {
        return todayOpenInterest != null
                && yesterdayOpenInterest != null
                && openInterestChangePercent != null
                && !futuresBuildUp.isBlank()
                && sourceStatus.toLowerCase().startsWith("live");
    }
}
