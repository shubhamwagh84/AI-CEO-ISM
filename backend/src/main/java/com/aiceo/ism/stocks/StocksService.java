package com.aiceo.ism.stocks;

import java.util.List;

import org.springframework.stereotype.Service;

import com.aiceo.ism.market.MarketDataProvider;

@Service
public class StocksService {
    private final MarketDataProvider marketDataProvider;

    public StocksService(MarketDataProvider marketDataProvider) {
        this.marketDataProvider = marketDataProvider;
    }

    public List<Stock> listStocks() {
        return marketDataProvider.listStocks();
    }

    public List<Stock> listStocks(int limit) {
        return marketDataProvider.listStocks(limit);
    }
}
