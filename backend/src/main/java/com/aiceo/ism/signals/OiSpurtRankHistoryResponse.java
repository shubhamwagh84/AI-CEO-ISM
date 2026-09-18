package com.aiceo.ism.signals;

import java.time.LocalDate;
import java.util.List;

public record OiSpurtRankHistoryResponse(
        String symbol,
        LocalDate tradingDay,
        int totalObservations,
        List<OiSpurtRankHistoryItem> items
) {
}
