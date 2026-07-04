package com.aiceo.ism.deals;

import java.time.OffsetDateTime;
import java.util.List;

public record InstitutionalDealUploadResponse(
        String dealType,
        OffsetDateTime uploadedAt,
        int recordCount,
        int uniqueSymbolCount,
        List<String> symbols,
        String symbolsCsv,
        List<InstitutionalDealItem> records
) {
}
