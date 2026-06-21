package com.aiceo.ism.ai;

import java.time.OffsetDateTime;
import java.util.List;

public record AiProviderStatus(
        String provider,
        String model,
        boolean available,
        List<String> enabledAgents,
        String message,
        OffsetDateTime lastChecked
) {
}
