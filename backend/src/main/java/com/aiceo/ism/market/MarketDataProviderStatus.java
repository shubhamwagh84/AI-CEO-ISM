package com.aiceo.ism.market;

import java.time.OffsetDateTime;
import java.util.List;

public record MarketDataProviderStatus(
        String activeProvider,
        String activeStatus,
        String zerodhaStatus,
        boolean zerodhaConfigured,
        boolean zerodhaSessionActive,
        boolean zerodhaLoginReady,
        String zerodhaRedirectUrl,
        boolean generatedFallbackEnabled,
        boolean productionReady,
        List<String> productionWarnings,
        String message,
        OffsetDateTime lastHealthCheck
) {
}
