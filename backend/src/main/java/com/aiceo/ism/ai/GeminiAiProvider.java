package com.aiceo.ism.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "gemini")
public class GeminiAiProvider implements AiProvider {
    private final String model;

    public GeminiAiProvider(@Value("${app.ai.gemini.model:gemini-1.5-pro}") String model) {
        this.model = model;
    }

    @Override
    public AiCompletion complete(AiPrompt prompt) {
        return AiCompletion.failure(providerName(), model, "Gemini provider is reserved for future integration.");
    }

    @Override
    public String providerName() {
        return "gemini";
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
