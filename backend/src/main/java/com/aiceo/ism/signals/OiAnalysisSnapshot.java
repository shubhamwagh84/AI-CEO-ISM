package com.aiceo.ism.signals;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record OiAnalysisSnapshot(
        LocalDate savedForDate,
        OffsetDateTime savedAt,
        int rowCount,
        List<OiAnalysisRow> rows
) {
}
