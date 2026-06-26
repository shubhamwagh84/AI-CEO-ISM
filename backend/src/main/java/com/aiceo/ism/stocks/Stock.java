package com.aiceo.ism.stocks;

public record Stock(
        String symbol,
        String companyName,
        String sector,
        String exchange
) {
    public Stock(String symbol, String companyName, String sector) {
        this(symbol, companyName, sector, "NSE");
    }

    public Stock {
        exchange = exchange == null || exchange.isBlank() ? "NSE" : exchange.trim().toUpperCase();
    }
}
