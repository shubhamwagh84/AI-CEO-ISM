package com.aiceo.ism.marketmovers;

import java.time.OffsetDateTime;

public record MarketMoverRankHistoryItem(
        int position,
        OffsetDateTime observedAt
) {
}
