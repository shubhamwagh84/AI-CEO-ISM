package com.aiceo.ism.market;

import java.util.Map;

public final class LiquidStockUniverse {
    private static final Map<String, String> SECTORS = Map.ofEntries(
            Map.entry("RELIANCE", "Energy"),
            Map.entry("TCS", "IT"),
            Map.entry("HDFCBANK", "Banking"),
            Map.entry("ICICIBANK", "Banking"),
            Map.entry("INFY", "IT"),
            Map.entry("LT", "Infrastructure"),
            Map.entry("SBIN", "Banking"),
            Map.entry("BHARTIARTL", "Telecom"),
            Map.entry("ITC", "FMCG"),
            Map.entry("AXISBANK", "Banking"),
            Map.entry("KOTAKBANK", "Banking"),
            Map.entry("HINDUNILVR", "FMCG"),
            Map.entry("BAJFINANCE", "Financial Services"),
            Map.entry("M&M", "Auto"),
            Map.entry("MARUTI", "Auto"),
            Map.entry("SUNPHARMA", "Pharma"),
            Map.entry("TITAN", "Consumer"),
            Map.entry("NTPC", "Power"),
            Map.entry("ULTRACEMCO", "Cement"),
            Map.entry("TATAMOTORS", "Auto"),
            Map.entry("HCLTECH", "IT"),
            Map.entry("POWERGRID", "Power"),
            Map.entry("ASIANPAINT", "Consumer"),
            Map.entry("TECHM", "IT"),
            Map.entry("WIPRO", "IT"),
            Map.entry("TATASTEEL", "Metals"),
            Map.entry("JSWSTEEL", "Metals"),
            Map.entry("ONGC", "Energy"),
            Map.entry("COALINDIA", "Metals"),
            Map.entry("ADANIENT", "Diversified"),
            Map.entry("ADANIPORTS", "Infrastructure"),
            Map.entry("BAJAJFINSV", "Financial Services"),
            Map.entry("HDFCLIFE", "Insurance"),
            Map.entry("SBILIFE", "Insurance"),
            Map.entry("GRASIM", "Diversified"),
            Map.entry("NESTLEIND", "FMCG"),
            Map.entry("CIPLA", "Pharma"),
            Map.entry("DRREDDY", "Pharma"),
            Map.entry("DIVISLAB", "Pharma"),
            Map.entry("APOLLOHOSP", "Healthcare")
    );

    private LiquidStockUniverse() {
    }

    public static String sector(String symbol) {
        return SECTORS.getOrDefault(symbol, "NSE Liquid");
    }
}
