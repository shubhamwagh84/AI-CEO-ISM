package com.aiceo.ism.signals;

public record DailyNewsImpactedStock(
        String symbol,
        String companyName,
        String impact,
        int confidence,
        String reason
) {
}
