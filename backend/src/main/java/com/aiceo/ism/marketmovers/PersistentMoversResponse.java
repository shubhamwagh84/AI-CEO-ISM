package com.aiceo.ism.marketmovers;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record PersistentMoversResponse(
        LocalDate tradingDay,
        OffsetDateTime generatedAt,
        Integer windowMinutes,
        OffsetDateTime windowStartedAt,
        int minimumObservations,
        String collectionStatus,
        List<PersistentMoverCategoryResult> categories
) {
}
