package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

public record InstitutionalFlowData(
        String symbol,
        String sourceStatus,
        Double fiiNetValueCrore,
        Double diiNetValueCrore,
        Boolean bulkDealFound,
        Boolean blockDealFound,
        Double deliveryPercent,
        Double openInterestChangePercent,
        String futuresBuildUp,
        List<String> evidence,
        List<String> warnings,
        OffsetDateTime lastUpdated
) {
    public InstitutionalFlowData {
        sourceStatus = sourceStatus == null || sourceStatus.isBlank() ? "unavailable" : sourceStatus;
        futuresBuildUp = futuresBuildUp == null ? "" : futuresBuildUp;
        evidence = evidence == null ? List.of() : evidence;
        warnings = warnings == null ? List.of() : warnings;
        lastUpdated = lastUpdated == null ? OffsetDateTime.now() : lastUpdated;
    }

    public boolean hasNumericEvidence() {
        return fiiNetValueCrore != null
                || diiNetValueCrore != null
                || bulkDealFound != null
                || blockDealFound != null
                || deliveryPercent != null
                || openInterestChangePercent != null
                || !futuresBuildUp.isBlank();
    }
}
