package com.aiceo.ism.marketmovers;

import java.util.List;

public record MarketMoverItem(
        int rank,
        String companyName,
        String stockUrl,
        String marketPrice,
        Double marketPriceValue,
        String changeText,
        Double changePercent,
        String volume,
        Long volumeValue,
        String matchedSymbol,
        String matchedExchange,
        String sourceStatus,
        List<Integer> rankHistory,
        Integer rankImprovement,
        Integer upwardMoves,
        Double momentumScore
) {
    public MarketMoverItem(
            int rank,
            String companyName,
            String stockUrl,
            String marketPrice,
            Double marketPriceValue,
            String changeText,
            Double changePercent,
            String volume,
            Long volumeValue,
            String matchedSymbol,
            String matchedExchange,
            String sourceStatus
    ) {
        this(
                rank,
                companyName,
                stockUrl,
                marketPrice,
                marketPriceValue,
                changeText,
                changePercent,
                volume,
                volumeValue,
                matchedSymbol,
                matchedExchange,
                sourceStatus,
                List.of(rank),
                0,
                0,
                0.0
        );
    }
}
