package com.aiceo.ism.signals;

public record OiSpurtItem(
        int rank,
        String symbol,
        Long latestOi,
        Long previousOi,
        Long changeInOi,
        Double changePercent,
        Long volume,
        Double futuresValue,
        Double optionsValue,
        Double totalValue,
        Double underlyingValue,
        String sourceStatus,
        java.util.List<Integer> rankHistory,
        Integer rankImprovement,
        Integer upwardMoves,
        Double momentumScore
) {
    public OiSpurtItem(
            int rank,
            String symbol,
            Long latestOi,
            Long previousOi,
            Long changeInOi,
            Double changePercent,
            Long volume,
            Double futuresValue,
            Double optionsValue,
            Double totalValue,
            Double underlyingValue,
            String sourceStatus
    ) {
        this(
                rank,
                symbol,
                latestOi,
                previousOi,
                changeInOi,
                changePercent,
                volume,
                futuresValue,
                optionsValue,
                totalValue,
                underlyingValue,
                sourceStatus,
                java.util.List.of(rank),
                0,
                0,
                0.0
        );
    }
}
