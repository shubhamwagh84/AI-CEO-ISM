package com.aiceo.ism.market;

import java.util.List;

import com.aiceo.ism.stocks.Stock;

public interface MarketDataProvider {
    List<Stock> listStocks();

    default List<Stock> listStocks(int limit) {
        return listStocks().stream()
                .limit(Math.max(1, limit))
                .toList();
    }

    default void prepareIntradayScan(List<Stock> stocks) {
    }

    default void finishIntradayScan() {
    }

    MarketContext marketContext();

    IntradaySnapshot intradaySnapshot(String symbol);

    default IntradaySnapshot intradaySnapshot(Stock stock) {
        return intradaySnapshot(stock == null ? null : stock.symbol());
    }

    default IntradaySnapshot fastIntradaySnapshot(Stock stock) {
        return intradaySnapshot(stock);
    }

    default String sourceStatus() {
        return "unavailable";
    }
}
