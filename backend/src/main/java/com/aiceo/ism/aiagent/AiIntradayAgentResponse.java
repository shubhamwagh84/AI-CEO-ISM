package com.aiceo.ism.aiagent;

import java.time.OffsetDateTime;
import java.util.List;

public record AiIntradayAgentResponse(
        OffsetDateTime generatedAt,
        String mode,
        String query,
        String sourceStatus,
        String summary,
        String marketRead,
        String dataFreshness,
        String analysisQuestion,
        String positiveAiSummary,
        String negativeAiSummary,
        List<AiIntradayStockInvestigation> stockInvestigations,
        String chiefReviewSummary,
        List<AiIntradayStockPick> positive,
        List<AiIntradayStockPick> negative,
        List<AiIntradayStockPick> rejected,
        List<AiIntradaySourceSummary> sources,
        List<String> warnings
) {
}
