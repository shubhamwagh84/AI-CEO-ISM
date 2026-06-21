package com.aiceo.ism.market;

public record ZerodhaLoginResponse(
        boolean configured,
        String loginUrl,
        String message
) {
}
