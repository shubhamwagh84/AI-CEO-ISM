package com.aiceo.ism.market;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Service;

@Service
public class ZerodhaAuthService {
    private static final String KITE_LOGIN_URL = "https://kite.zerodha.com/connect/login";
    private static final String PROVIDER = "zerodha";

    private final ZerodhaAuthConfig config;
    private final ZerodhaTokenExchangeClient tokenExchangeClient;
    private final BrokerSessionRepository brokerSessionRepository;

    public ZerodhaAuthService(
            ZerodhaAuthConfig config,
            ZerodhaTokenExchangeClient tokenExchangeClient,
            BrokerSessionRepository brokerSessionRepository
    ) {
        this.config = config;
        this.tokenExchangeClient = tokenExchangeClient;
        this.brokerSessionRepository = brokerSessionRepository;
    }

    public ZerodhaLoginResponse login() {
        if (!config.configured()) {
            return new ZerodhaLoginResponse(
                    false,
                    "",
                    "Zerodha is not configured. Add kite.api-key, kite.api-secret, and kite.redirect-url in application.properties first."
            );
        }

        String loginUrl = KITE_LOGIN_URL
                + "?v=3"
                + "&api_key=" + encode(config.apiKey());
        return new ZerodhaLoginResponse(
                true,
                loginUrl,
                "Open this URL to start Zerodha Kite Connect login. On callback, backend will exchange and store the access token."
        );
    }

    public ZerodhaCallbackResponse callback(String requestToken, String status) {
        if (!config.configured()) {
            return new ZerodhaCallbackResponse(
                    "not_configured",
                    "Zerodha callback received, but backend keys are not configured. No session was recorded.",
                    false,
                    false,
                    "",
                    "",
                    null
            );
        }

        if (requestToken == null || requestToken.isBlank()) {
            return new ZerodhaCallbackResponse(
                    "missing_request_token",
                    "Zerodha callback did not include request_token. Please retry login.",
                    true,
                    false,
                    "",
                    "",
                    null
            );
        }

        ZerodhaTokenExchangeResult exchangeResult = tokenExchangeClient.exchange(requestToken);
        if (!exchangeResult.success()) {
            return new ZerodhaCallbackResponse(
                    "token_exchange_failed",
                    "Zerodha request_token was received, but token exchange failed: " + exchangeResult.errorMessage(),
                    true,
                    false,
                    "",
                    "",
                    null
            );
        }

        brokerSessionRepository.save(PROVIDER, exchangeResult.sessionData(), exchangeResult.rawResponse());
        return new ZerodhaCallbackResponse(
                status == null || status.isBlank() ? "received" : status,
                "Zerodha access token exchanged and stored in backend. Live Zerodha provider is ready when app.market-data-provider=zerodha.",
                true,
                true,
                exchangeResult.sessionData().userId(),
                exchangeResult.sessionData().userName(),
                brokerSessionRepository.find(PROVIDER).map(BrokerSession::connectedAt).orElse(null)
        );
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
