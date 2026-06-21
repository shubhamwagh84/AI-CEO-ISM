package com.aiceo.ism.market;

import java.time.OffsetDateTime;

public record BrokerSession(
        String provider,
        String accessToken,
        String publicToken,
        String userId,
        String userName,
        String broker,
        OffsetDateTime connectedAt,
        OffsetDateTime updatedAt
) {
}
