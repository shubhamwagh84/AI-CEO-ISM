package com.aiceo.ism.market;

import org.springframework.stereotype.Service;

@Service
public class MarketService {
    private final MarketDataProvider marketDataProvider;

    public MarketService(MarketDataProvider marketDataProvider) {
        this.marketDataProvider = marketDataProvider;
    }

    public MarketContext context() {
        return marketDataProvider.marketContext();
    }
}
