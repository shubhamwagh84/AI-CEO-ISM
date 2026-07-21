package com.aiceo.ism.signals;

public record OiTrendAiRequest(
        String symbol,
        Double currentPrice,
        Long latestOi,
        Long previousOi,
        Long changeInOi,
        Double changePercent,
        Long volume,
        Double futuresValue,
        Double optionsValue,
        Double premiumValue,
        Double totalValue,
        Double underlyingValue,
        Integer rank,
        String rankPath,
        Double previousReportChangePercent,
        Double reportChangePercentDelta
) {
}
