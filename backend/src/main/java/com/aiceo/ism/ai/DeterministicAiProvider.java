package com.aiceo.ism.ai;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "deterministic", matchIfMissing = true)
public class DeterministicAiProvider implements AiProvider {
    @Override
    public AiCompletion complete(AiPrompt prompt) {
        return AiCompletion.failure(providerName(), model(), "AI provider is set to deterministic mode; scanner rules are active.");
    }

    @Override
    public String providerName() {
        return "deterministic";
    }

    @Override
    public String model() {
        return "rules-engine";
    }

    @Override
    public boolean available() {
        return false;
    }
}
