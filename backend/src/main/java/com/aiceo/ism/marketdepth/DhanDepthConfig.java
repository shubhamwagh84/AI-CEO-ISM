package com.aiceo.ism.marketdepth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DhanDepthConfig {
    private final String clientId;
    private final String accessToken;
    private final String websocketUrl;

    public DhanDepthConfig(
            @Value("${dhan.client-id:}") String clientId,
            @Value("${dhan.access-token:}") String accessToken,
            @Value("${dhan.depth.websocket-url:wss://full-depth-api.dhan.co/twohundreddepth}") String websocketUrl
    ) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.websocketUrl = websocketUrl;
    }

    public String clientId() {
        return clientId;
    }

    public String accessToken() {
        return accessToken;
    }

    public String websocketUrl() {
        return websocketUrl;
    }

    public boolean configured() {
        return !clientId.isBlank() && !accessToken.isBlank();
    }
}
