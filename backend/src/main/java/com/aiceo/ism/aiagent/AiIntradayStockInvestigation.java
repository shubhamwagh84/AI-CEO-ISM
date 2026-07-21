package com.aiceo.ism.aiagent;

import java.util.List;

public record AiIntradayStockInvestigation(
        int rank,
        String symbol,
        String companyName,
        List<String> sections,
        String investigationQuestion,
        String aiReturned,
        String whyTrending,
        String newsAndSectorImpact,
        String todayMoveRead,
        String bubbleCheck,
        String finalSummary,
        String verdict,
        int positivePercent,
        int negativePercent,
        int confidence,
        List<String> evidence,
        List<String> risks
) {
}
