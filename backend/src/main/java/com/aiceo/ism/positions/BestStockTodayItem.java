package com.aiceo.ism.positions;

import java.util.List;

public record BestStockTodayItem(
        int rank,
        String symbol,
        String companyName,
        String bias,
        int score,
        Integer topGainerRank,
        Integer topLoserRank,
        Integer volumeShockerRank,
        Integer topVolumeRank,
        boolean fno,
        boolean nifty500,
        boolean bulkDeal,
        boolean blockDeal,
        int seenCount,
        String firstSeenAt,
        String lastSeenAt,
        List<BestStockSource> sources,
        String reason
) {
}
