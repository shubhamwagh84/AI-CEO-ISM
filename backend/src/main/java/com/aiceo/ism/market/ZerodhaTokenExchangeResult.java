package com.aiceo.ism.market;

public record ZerodhaTokenExchangeResult(
        boolean success,
        ZerodhaSessionData sessionData,
        String rawResponse,
        String errorMessage
) {
}
