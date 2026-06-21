package com.aiceo.ism.ai;

public record AiCommandIntent(
        String scanType,
        int limit,
        String riskPreference,
        String requestedAction,
        String explanation
) {
    public AiCommandIntent {
        scanType = scanType == null || scanType.isBlank() ? "INTRADAY" : scanType.trim().toUpperCase();
        riskPreference = riskPreference == null || riskPreference.isBlank() ? "ANY" : riskPreference.trim().toUpperCase();
        requestedAction = requestedAction == null || requestedAction.isBlank() ? "SCAN" : requestedAction.trim().toUpperCase();
        explanation = explanation == null || explanation.isBlank() ? "CEO interpreted the request as an intraday scan." : explanation.trim();
        limit = Math.max(1, Math.min(500, limit));
    }
}
