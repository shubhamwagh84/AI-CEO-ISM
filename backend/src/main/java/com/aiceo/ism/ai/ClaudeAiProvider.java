package com.aiceo.ism.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "claude")
public class ClaudeAiProvider implements AiProvider {
    private final String model;

    public ClaudeAiProvider(@Value("${app.ai.claude.model:claude-3-5-sonnet-latest}") String model) {
        this.model = model;
    }

    @Override
    public AiCompletion complete(AiPrompt prompt) {
        return AiCompletion.failure(providerName(), model, "Claude provider is reserved for future integration.");
    }

    @Override
    public String providerName() {
        return "claude";
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public boolean available() {
        return false;
    }
}
