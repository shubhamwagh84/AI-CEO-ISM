package com.aiceo.ism.stocks;

import org.springframework.stereotype.Service;

import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.ZerodhaHistoricalCandleService;

@Service
public class StockCandleService {
    private final MarketDataProvider marketDataProvider;
    private final ZerodhaHistoricalCandleService zerodhaHistoricalCandleService;

    public StockCandleService(
            MarketDataProvider marketDataProvider,
            ZerodhaHistoricalCandleService zerodhaHistoricalCandleService
    ) {
        this.marketDataProvider = marketDataProvider;
        this.zerodhaHistoricalCandleService = zerodhaHistoricalCandleService;
    }

    public StockCandlesResponse candles(String symbol, String interval) {
        return candles(symbol, "NSE", interval);
    }

    public StockCandlesResponse candles(String symbol, String exchange, String interval) {
        String normalizedSymbol = symbol.toUpperCase();
        String normalizedExchange = exchange == null || exchange.isBlank() ? "NSE" : exchange.trim().toUpperCase();
        String normalizedInterval = normalizeInterval(interval);
        StockCandlesResponse zerodhaCandles = zerodhaHistoricalCandleService.candles(normalizedSymbol, normalizedExchange, normalizedInterval);
        if (!zerodhaCandles.candles().isEmpty()) {
            return zerodhaCandles;
        }

        return new StockCandlesResponse(
                normalizedSymbol,
                normalizedInterval,
                marketDataProvider.sourceStatus().equalsIgnoreCase("test-data") ? "test-data" : "unavailable",
                java.time.OffsetDateTime.now(),
                java.util.List.of()
        );
    }

    private String normalizeInterval(String interval) {
        if (interval == null || interval.isBlank()) {
            return "5m";
        }
        return switch (interval.toLowerCase()) {
            case "1m", "5m", "15m" -> interval.toLowerCase();
            default -> "5m";
        };
    }

}
