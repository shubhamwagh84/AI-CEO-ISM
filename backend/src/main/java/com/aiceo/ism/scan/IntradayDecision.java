package com.aiceo.ism.scan;

public record IntradayDecision(
        String action,
        int confidence,
        String riskLevel,
        String qaStatus,
        String reason,
        double entryPrice,
        double target1,
        double target2,
        double stopLoss,
        double riskRewardRatio,
        String positionSizeSuggestion,
        int technicalScore,
        int volumeScore,
        int riskScore
) {
}
