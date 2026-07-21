package com.aiceo.ism.aiagent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

class AiIntradayCandidateContext {
    final String symbol;
    String companyName = "";
    final Set<String> sources = new LinkedHashSet<>();
    final List<String> evidence = new ArrayList<>();
    Double currentPrice;
    Double previousClose;
    Double changePercent;
    Long volume;
    Double oiChangePercent;
    Double oiChange;

    AiIntradayCandidateContext(String symbol) {
        this.symbol = symbol;
    }

    int positiveScore() {
        int score = 0;
        if (sources.contains("Top Gainers")) score += 4;
        if (sources.contains("Volume Shockers")) score += 2;
        if (sources.contains("Top By Volume")) score += 1;
        if (sources.contains("Bulk Deal")) score += 1;
        if (sources.contains("Block Deal")) score += 1;
        if (oiChangePercent != null && oiChangePercent > 8) score += 2;
        if (changePercent != null && changePercent > 0.4) score += 3;
        if (volume != null && volume > 0) score += 1;
        return score;
    }

    int negativeScore() {
        int score = 0;
        if (sources.contains("Top Losers")) score += 4;
        if (sources.contains("Volume Shockers")) score += 1;
        if (oiChangePercent != null && oiChangePercent > 8) score += 1;
        if (changePercent != null && changePercent < -0.4) score += 3;
        if (changePercent != null && changePercent < -2) score += 1;
        return score;
    }
}
