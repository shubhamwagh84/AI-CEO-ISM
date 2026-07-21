package com.aiceo.ism.market;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.aiceo.ism.stocks.Stock;

@Component
public class TestDataMarketDataProvider implements MarketDataProvider {
    private static final List<String> SECTORS = List.of(
            "Banking",
            "IT",
            "Auto",
            "Pharma",
            "Energy",
            "Infrastructure",
            "FMCG",
            "Metals",
            "Telecom",
            "Financial Services"
    );

    @Override
    public List<Stock> listStocks() {
        List<Stock> stocks = new ArrayList<>(List.of(
                new Stock("RELIANCE", "Reliance Industries Ltd", "Energy"),
                new Stock("TCS", "Tata Consultancy Services Ltd", "IT"),
                new Stock("HDFCBANK", "HDFC Bank Ltd", "Banking"),
                new Stock("ICICIBANK", "ICICI Bank Ltd", "Banking"),
                new Stock("INFY", "Infosys Ltd", "IT"),
                new Stock("LT", "Larsen & Toubro Ltd", "Infrastructure"),
                new Stock("SBIN", "State Bank of India", "Banking"),
                new Stock("BHARTIARTL", "Bharti Airtel Ltd", "Telecom"),
                new Stock("TATAMOTORS", "Tata Motors Ltd", "Auto"),
                new Stock("SUNPHARMA", "Sun Pharmaceutical Industries Ltd", "Pharma")
        ));

        for (int index = 11; index <= 650; index++) {
            String symbol = "NSEDATA" + String.format("%03d", index);
            String sector = SECTORS.get(index % SECTORS.size());
            stocks.add(new Stock(symbol, "NSE Test Company " + index + " Ltd", sector));
        }

        return stocks;
    }

    @Override
    public MarketContext marketContext() {
        return new MarketContext(
                "Bullish",
                "Medium",
                "Buy",
                0.42,
                0.31,
                13.8,
                "Advances leading declines in test data universe",
                38,
                21,
                4,
                List.of("Banking", "Auto", "IT"),
                List.of("Metals", "FMCG"),
                "test-data",
                OffsetDateTime.now()
        );
    }

    @Override
    public IntradaySnapshot intradaySnapshot(String symbol) {
        int seed = Math.abs(symbol.hashCode() % 100);
        double currentPrice = round(650 + seed * 12.75);
        boolean bearishSetup = seed % 6 == 0;
        double open = round(currentPrice * (bearishSetup ? 1.008 : 0.992));
        double high = round(currentPrice * (bearishSetup ? 1.011 : 1.018));
        double low = round(currentPrice * (bearishSetup ? 0.972 : 0.981));
        double previousClose = round(currentPrice * (bearishSetup ? 1.014 : 0.987));
        long averageVolume = 1_200_000L + (seed * 15_000L);
        double relativeVolume = round(1.1 + (seed % 7) * 0.18);
        long volume = Math.round(averageVolume * relativeVolume);
        double vwap = round(currentPrice * (bearishSetup ? 1.006 : 0.996));
        double ema9 = round(currentPrice * (bearishSetup ? 0.994 : seed % 2 == 0 ? 1.003 : 0.997));
        double ema20 = round(currentPrice * (bearishSetup ? 1.002 : 0.998));
        double rsi = round(bearishSetup ? 34 + (seed % 10) : 44 + (seed % 30));
        double atr = round(Math.max(currentPrice * 0.006, (high - low) * 0.5));
        double openingRangeHigh = round(open * 1.002);
        double openingRangeLow = round(open * 0.998);

        return new IntradaySnapshot(
                symbol,
                currentPrice,
                open,
                high,
                low,
                previousClose,
                volume,
                averageVolume,
                relativeVolume,
                vwap,
                ema9,
                ema20,
                rsi,
                atr,
                openingRangeHigh,
                openingRangeLow
        );
    }

    @Override
    public String sourceStatus() {
        return "test-data";
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
