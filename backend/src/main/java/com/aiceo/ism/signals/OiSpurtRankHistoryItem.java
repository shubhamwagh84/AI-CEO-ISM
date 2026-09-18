package com.aiceo.ism.signals;

import java.time.OffsetDateTime;

public record OiSpurtRankHistoryItem(
        int position,
        OffsetDateTime observedAt
) {
}
