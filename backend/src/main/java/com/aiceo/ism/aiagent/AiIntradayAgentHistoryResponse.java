package com.aiceo.ism.aiagent;

import java.util.List;

public record AiIntradayAgentHistoryResponse(
        AiIntradayAgentHistoryItem latest,
        List<AiIntradayAgentHistoryItem> history
) {
}
