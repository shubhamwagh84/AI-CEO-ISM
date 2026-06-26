package com.aiceo.ism.scan;

import java.util.List;

import com.aiceo.ism.stocks.Stock;

public record DynamicUniverseResult(
        List<Stock> stocks,
        int poolSize,
        int scoredCount,
        int requestedScanSize,
        int fullAnalysisLimit,
        boolean dynamic,
        String summary,
        List<DynamicUniverseCandidate> topCandidates
) {
}
