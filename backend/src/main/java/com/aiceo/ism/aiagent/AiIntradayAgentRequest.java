package com.aiceo.ism.aiagent;

public record AiIntradayAgentRequest(
        String command,
        Boolean includeNifty,
        Boolean includeBulkDeals,
        Boolean includeBlockDeals,
        Boolean includeFnoStocks,
        Boolean includeTopGainers,
        Boolean includeTopLosers,
        Boolean includeVolumeShockers,
        Boolean includeTopVolume,
        Boolean includeOiStocks
) {
    public boolean includeNiftySource() {
        return includeNifty != null && includeNifty;
    }

    public boolean includeBulkDealSource() {
        return includeBulkDeals == null || includeBulkDeals;
    }

    public boolean includeBlockDealSource() {
        return includeBlockDeals == null || includeBlockDeals;
    }

    public boolean includeFnoStockSource() {
        return includeFnoStocks != null && includeFnoStocks;
    }

    public boolean includeTopGainerSource() {
        return includeTopGainers == null || includeTopGainers;
    }

    public boolean includeTopLoserSource() {
        return includeTopLosers == null || includeTopLosers;
    }

    public boolean includeVolumeShockerSource() {
        return includeVolumeShockers == null || includeVolumeShockers;
    }

    public boolean includeTopVolumeSource() {
        return includeTopVolume == null || includeTopVolume;
    }

    public boolean includeOiStockSource() {
        return includeOiStocks == null || includeOiStocks;
    }

    public boolean anySourceEnabled() {
        return includeNiftySource()
                || includeBulkDealSource()
                || includeBlockDealSource()
                || includeFnoStockSource()
                || includeTopGainerSource()
                || includeTopLoserSource()
                || includeVolumeShockerSource()
                || includeTopVolumeSource()
                || includeOiStockSource();
    }
}
