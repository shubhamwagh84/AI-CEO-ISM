package com.aiceo.ism.ai;

import java.util.List;

public record AiAgentAnalysis(
        String signal,
        int scoreAdjustment,
        String summary,
        List<String> evidence,
        List<String> warnings
) {
    public AiAgentAnalysis {
        signal = safe(signal, "Neutral");
        scoreAdjustment = Math.max(-2, Math.min(2, scoreAdjustment));
        summary = safe(summary, "AI analysis was not available; deterministic scanner logic was used.");
        evidence = evidence == null ? List.of() : evidence.stream().filter(item -> item != null && !item.isBlank()).limit(5).toList();
        warnings = warnings == null ? List.of() : warnings.stream().filter(item -> item != null && !item.isBlank()).limit(5).toList();
    }

    private static String safe(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
