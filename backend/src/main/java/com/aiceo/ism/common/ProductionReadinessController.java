package com.aiceo.ism.common;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductionReadinessController {
    private final boolean productionMode;
    private final String marketDataProvider;
    private final String aiProvider;
    private final boolean openAiKeyConfigured;
    private final boolean claudeKeyConfigured;
    private final boolean kiteKeyConfigured;
    private final boolean kiteSecretConfigured;
    private final String datasourceUrl;
    private final String authTokenSecret;
    private final boolean localPropertySecretsAllowed;

    public ProductionReadinessController(
            @Value("${app.production-mode:false}") boolean productionMode,
            @Value("${app.market-data-provider:zerodha}") String marketDataProvider,
            @Value("${app.ai.provider:deterministic}") String aiProvider,
            @Value("${app.ai.openai.api-key:}") String openAiApiKey,
            @Value("${app.ai.claude.api-key:}") String claudeApiKey,
            @Value("${kite.api-key:}") String kiteApiKey,
            @Value("${kite.api-secret:}") String kiteApiSecret,
            @Value("${spring.datasource.url:}") String datasourceUrl,
            @Value("${app.auth-token-secret:}") String authTokenSecret,
            @Value("${app.secrets.allow-local-properties:true}") boolean localPropertySecretsAllowed
    ) {
        this.productionMode = productionMode;
        this.marketDataProvider = marketDataProvider;
        this.aiProvider = aiProvider;
        this.openAiKeyConfigured = openAiApiKey != null && !openAiApiKey.isBlank();
        this.claudeKeyConfigured = claudeApiKey != null && !claudeApiKey.isBlank();
        this.kiteKeyConfigured = kiteApiKey != null && !kiteApiKey.isBlank();
        this.kiteSecretConfigured = kiteApiSecret != null && !kiteApiSecret.isBlank();
        this.datasourceUrl = datasourceUrl == null ? "" : datasourceUrl;
        this.authTokenSecret = authTokenSecret == null ? "" : authTokenSecret;
        this.localPropertySecretsAllowed = localPropertySecretsAllowed;
    }

    @GetMapping("/api/readiness")
    ReadinessStatus readiness() {
        List<String> warnings = new ArrayList<>();
        if (!productionMode) {
            warnings.add("Production mode is disabled; this is expected for local MVP testing.");
        }
        if ("zerodha".equalsIgnoreCase(marketDataProvider) && (!kiteKeyConfigured || !kiteSecretConfigured)) {
            warnings.add("Zerodha provider is selected but Kite credentials are not fully configured.");
        }
        if ("openai".equalsIgnoreCase(aiProvider) && !openAiKeyConfigured) {
            warnings.add("OpenAI provider is selected but API key is not configured.");
        }
        if ("claude".equalsIgnoreCase(aiProvider) && !claudeKeyConfigured) {
            warnings.add("Claude provider is selected but Anthropic API key is not configured.");
        }
        if (datasourceUrl.toLowerCase().contains(":h2:mem:") || datasourceUrl.toLowerCase().contains(":h2:file:")) {
            warnings.add("H2 database is suitable for local MVP testing; use a managed database before production.");
        }
        if (authTokenSecret.toLowerCase().contains("dev") || authTokenSecret.toLowerCase().contains("test") || authTokenSecret.length() < 32) {
            warnings.add("Auth token secret is local/test strength; rotate to a strong environment-provided secret before production.");
        }
        if (localPropertySecretsAllowed) {
            warnings.add("Local property secrets are allowed. This is acceptable for local MVP testing, but use environment variables or a secret manager before production.");
        }
        return new ReadinessStatus(
                warnings.isEmpty() ? "ready" : "attention",
                productionMode,
                marketDataProvider,
                aiProvider,
                localPropertySecretsAllowed,
                warnings,
                OffsetDateTime.now()
        );
    }

    private record ReadinessStatus(
            String status,
            boolean productionMode,
            String marketDataProvider,
            String aiProvider,
            boolean localPropertySecretsAllowed,
            List<String> warnings,
            OffsetDateTime checkedAt
    ) {
    }
}
