package com.aiceo.ism.scan;

import java.util.List;

public record ScreenerResult(
        List<ScreenerRow> rows,
        int universeSize,
        int analyzedCount,
        int matchedCount,
        int maxIndicatorFetchCount,
        String summary
) {
}
