package com.aiceo.ism.market;

import java.time.OffsetDateTime;

public record ZerodhaCallbackResponse(
        String status,
        String message,
        boolean tokenExchangeImplemented,
        boolean sessionStored,
        String userId,
        String userName,
        OffsetDateTime receivedAt
) {
}
