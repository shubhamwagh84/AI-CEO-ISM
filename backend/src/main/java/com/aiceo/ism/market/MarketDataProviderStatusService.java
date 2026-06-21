package com.aiceo.ism.market;

import java.util.ArrayList;
import java.util.List;
import java.time.OffsetDateTime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class MarketDataProviderStatusService {
    private final String activeProvider;
    private final String authTokenSecret;
    private final String dataSourceUrl;
    private final ZerodhaAuthConfig zerodhaAuthConfig;
    private final BrokerSessionRepository brokerSessionRepository;

    public MarketDataProviderStatusService(
            @Value("${app.market-data-provider:zerodha}") String activeProvider,
            @Value("${app.auth-token-secret:}") String authTokenSecret,
            @Value("${spring.datasource.url:}") String dataSourceUrl,
            ZerodhaAuthConfig zerodhaAuthConfig,
            BrokerSessionRepository brokerSessionRepository
    ) {
        this.activeProvider = activeProvider;
        this.authTokenSecret = authTokenSecret;
        this.dataSourceUrl = dataSourceUrl;
        this.zerodhaAuthConfig = zerodhaAuthConfig;
        this.brokerSessionRepository = brokerSessionRepository;
    }

    public MarketDataProviderStatus status() {
        boolean zerodhaConfigured = zerodhaAuthConfig.configured();
        boolean zerodhaSessionActive = brokerSessionRepository.exists("zerodha");
        String normalizedProvider = activeProvider.toLowerCase();
        String activeStatus = activeStatus(normalizedProvider, zerodhaConfigured, zerodhaSessionActive);
        String zerodhaStatus = zerodhaSessionActive
                ? "connected, token stored"
                : zerodhaConfigured ? "configured, login ready" : "not configured";
        List<String> productionWarnings = productionWarnings(normalizedProvider, zerodhaConfigured, zerodhaSessionActive);

        return new MarketDataProviderStatus(
                normalizedProvider,
                activeStatus,
                zerodhaStatus,
                zerodhaConfigured,
                zerodhaSessionActive,
                zerodhaConfigured,
                zerodhaAuthConfig.redirectUrl(),
                false,
                productionWarnings.isEmpty(),
                productionWarnings,
                message(normalizedProvider, zerodhaConfigured, zerodhaSessionActive),
                OffsetDateTime.now()
        );
    }

    private String activeStatus(String provider, boolean zerodhaConfigured, boolean zerodhaSessionActive) {
        if (provider.equals("test-data")) {
            return "test-data";
        }
        if (provider.equals("zerodha") && zerodhaConfigured && zerodhaSessionActive) {
            return "healthy";
        }
        if (provider.equals("zerodha")) {
            return "unavailable";
        }
        return "unsupported provider";
    }

    private String message(String provider, boolean zerodhaConfigured, boolean zerodhaSessionActive) {
        if (provider.equals("test-data")) {
            return "Test data provider is active. Use only for automated tests or local UI checks.";
        }
        if (provider.equals("zerodha") && zerodhaConfigured && zerodhaSessionActive) {
            return "Zerodha provider is active. Scanner uses live quotes and candles; no generated market-data fallback is enabled.";
        }
        if (provider.equals("zerodha") && !zerodhaConfigured) {
            return "Zerodha provider is selected, but Kite API config is missing. Scans will not run until configured.";
        }
        if (provider.equals("zerodha")) {
            return "Zerodha provider is selected, but login is not completed. Scans will not run until the session is active.";
        }
        return "Configured provider is not supported. Scans will not run until a supported real provider is configured.";
    }

    private List<String> productionWarnings(String provider, boolean zerodhaConfigured, boolean zerodhaSessionActive) {
        List<String> warnings = new ArrayList<>();
        String normalizedSecret = authTokenSecret == null ? "" : authTokenSecret.trim().toLowerCase();
        if (normalizedSecret.isBlank() || normalizedSecret.contains("dev") || normalizedSecret.contains("change")) {
            warnings.add("Auth token secret is still a development-style value. Replace it before production.");
        }
        if (dataSourceUrl != null && dataSourceUrl.toLowerCase().contains(":h2:")) {
            warnings.add("H2 database is suitable for local testing only. Use a managed production database before launch.");
        }
        if (provider.equals("test-data")) {
            warnings.add("Test data provider is active. Production scans need Zerodha or another live broker/data provider.");
        }
        if (provider.equals("zerodha") && !zerodhaConfigured) {
            warnings.add("Zerodha provider is selected but API credentials are not configured.");
        }
        if (provider.equals("zerodha") && zerodhaConfigured && !zerodhaSessionActive) {
            warnings.add("Zerodha API is configured but login/session is not active.");
        }
        if (zerodhaConfigured) {
            warnings.add("Broker credentials are configured for local use. Move them to environment variables or a secret manager before production.");
        }
        return warnings;
    }
}
