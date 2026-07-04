package com.aiceo.ism.marketmovers;

import java.util.Arrays;

public enum MarketMoverCategory {
    TOP_GAINERS(
            "top-gainers",
            "Top Gainers",
            "https://groww.in/markets/top-gainers?index=GIDXNIFTYTOTALMCAP"
    ),
    TOP_LOSERS(
            "top-losers",
            "Top Losers",
            "https://groww.in/markets/top-losers?index=GIDXNIFTYTOTALMCAP"
    ),
    VOLUME_SHOCKERS(
            "volume-shockers",
            "Volume Shockers",
            "https://groww.in/markets/volume-shockers"
    ),
    TOP_VOLUME(
            "top-volume",
            "Top By Volume",
            "https://groww.in/markets/top-volume?index=GIDXNIFTYTOTALMCAP"
    );

    private final String code;
    private final String label;
    private final String sourceUrl;

    MarketMoverCategory(String code, String label, String sourceUrl) {
        this.code = code;
        this.label = label;
        this.sourceUrl = sourceUrl;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public String sourceUrl() {
        return sourceUrl;
    }

    public static MarketMoverCategory fromCode(String code) {
        return Arrays.stream(values())
                .filter(category -> category.code.equalsIgnoreCase(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown market mover category: " + code));
    }
}
