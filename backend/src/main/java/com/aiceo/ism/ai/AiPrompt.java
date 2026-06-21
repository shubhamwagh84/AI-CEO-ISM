package com.aiceo.ism.ai;

public record AiPrompt(
        String agentName,
        String systemPrompt,
        String userPrompt
) {
}
