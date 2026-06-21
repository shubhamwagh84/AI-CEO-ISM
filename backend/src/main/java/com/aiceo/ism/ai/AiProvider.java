package com.aiceo.ism.ai;

public interface AiProvider {
    AiCompletion complete(AiPrompt prompt);

    String providerName();

    String model();

    boolean available();
}
