package com.aiceo.ism.market;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ZerodhaAuthConfig {
    private final String apiKey;
    private final String apiSecret;
    private final String redirectUrl;
    private final String apiBaseUrl;

    public ZerodhaAuthConfig(
            @Value("${kite.api-key:}") String apiKey,
            @Value("${kite.api-secret:}") String apiSecret,
            @Value("${kite.redirect-url:}") String redirectUrl,
            @Value("${kite.api-base-url:https://api.kite.trade}") String apiBaseUrl
    ) {
        this.apiKey = apiKey;
        this.apiSecret = apiSecret;
        this.redirectUrl = redirectUrl;
        this.apiBaseUrl = apiBaseUrl;
    }

    public String apiKey() {
        return apiKey;
    }

    public String apiSecret() {
        return apiSecret;
    }

    public String redirectUrl() {
        return redirectUrl;
    }

    public String apiBaseUrl() {
        return apiBaseUrl;
    }

    public boolean configured() {
        return !apiKey.isBlank() && !apiSecret.isBlank() && !redirectUrl.isBlank();
    }
}
