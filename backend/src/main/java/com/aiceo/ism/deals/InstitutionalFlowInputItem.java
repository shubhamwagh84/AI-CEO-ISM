package com.aiceo.ism.deals;

import java.time.LocalDate;

public record InstitutionalFlowInputItem(
        int rowIndex,
        String category,
        LocalDate tradeDate,
        double buyValue,
        double sellValue,
        double netValue,
        String rawPayload
) {
}
