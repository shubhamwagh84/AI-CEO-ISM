package com.aiceo.ism.signals;

public record OiAnalysisRow(
        String symbol,
        Double latestOi,
        Double previousOi,
        Double changeInOi,
        Double changePercent,
        Double volume,
        Double futuresValue,
        Double optionsValue,
        Double premiumValue,
        Double totalValue,
        Double underlyingValue
) {
}
