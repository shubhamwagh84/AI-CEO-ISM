package com.aiceo.ism.aiagent;

import java.util.List;

public record AiIntradayStockPick(
        int rank,
        String symbol,
        String companyName,
        String side,
        String action,
        String whyTrending,
        String intradayReason,
        String trendContinuation,
        String entryTiming,
        String normalisationPoint,
        int confidence,
        Double currentPrice,
        Double changePercent,
        Long volume,
        Double oiChangePercent,
        List<String> sources,
        List<String> evidence,
        List<String> risks
) {
}
