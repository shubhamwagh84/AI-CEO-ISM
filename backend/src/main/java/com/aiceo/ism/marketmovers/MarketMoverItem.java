package com.aiceo.ism.marketmovers;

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
        String sourceStatus
) {
}
