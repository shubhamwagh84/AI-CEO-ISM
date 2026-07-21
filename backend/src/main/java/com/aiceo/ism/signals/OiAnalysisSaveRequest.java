package com.aiceo.ism.signals;

import java.util.List;

public record OiAnalysisSaveRequest(
        String rawJson,
        List<OiAnalysisRow> rows
) {
}
