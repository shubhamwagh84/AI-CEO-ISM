package com.aiceo.ism.market;

public record ZerodhaSessionData(
        String accessToken,
        String publicToken,
        String userId,
        String userName,
        String broker
) {
}
