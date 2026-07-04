package com.aiceo.ism.deals;

import java.time.OffsetDateTime;
import java.util.List;

public record InstitutionalFlowUploadResponse(
        OffsetDateTime uploadedAt,
        int recordCount,
        double fiiNetValueCrore,
        double diiNetValueCrore,
        double totalNetValueCrore,
        List<InstitutionalFlowInputItem> records
) {
}
