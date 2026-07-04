package com.aiceo.ism.deals;

public record InstitutionalDealItem(
        int rowIndex,
        String symbol,
        String rawPayload
) {
}
