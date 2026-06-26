package com.aiceo.ism.scan;

import java.util.List;

public record ScanUniverseAudit(
        int fetchedCount,
        int zerodhaMappedCount,
        int zerodhaUnavailableCount,
        int candidateCount,
        int analyzedCount,
        int notSelectedCount,
        int skippedCount,
        int rankedCount,
        List<ScanUniverseStock> fetchedStocks,
        List<ScanUniverseStock> zerodhaMappedStocks,
        List<ScanUniverseStock> zerodhaUnavailableStocks,
        List<ScanUniverseStock> analyzedStocks,
        List<ScanUniverseStock> notSelectedStocks,
        List<ScanUniverseStock> skippedStocks,
        List<ScanUniverseStock> rankedStocks
) {
    public ScanUniverseAudit {
        fetchedStocks = fetchedStocks == null ? List.of() : List.copyOf(fetchedStocks);
        zerodhaMappedStocks = zerodhaMappedStocks == null ? List.of() : List.copyOf(zerodhaMappedStocks);
        zerodhaUnavailableStocks = zerodhaUnavailableStocks == null ? List.of() : List.copyOf(zerodhaUnavailableStocks);
        analyzedStocks = analyzedStocks == null ? List.of() : List.copyOf(analyzedStocks);
        notSelectedStocks = notSelectedStocks == null ? List.of() : List.copyOf(notSelectedStocks);
        skippedStocks = skippedStocks == null ? List.of() : List.copyOf(skippedStocks);
        rankedStocks = rankedStocks == null ? List.of() : List.copyOf(rankedStocks);
    }
}
