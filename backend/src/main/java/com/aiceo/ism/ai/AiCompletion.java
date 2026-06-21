package com.aiceo.ism.ai;

public record AiCompletion(
        boolean success,
        String provider,
        String model,
        String outputText,
        String errorMessage
) {
    public static AiCompletion success(String provider, String model, String outputText) {
        return new AiCompletion(true, provider, model, outputText, null);
    }

    public static AiCompletion failure(String provider, String model, String errorMessage) {
        return new AiCompletion(false, provider, model, "", errorMessage);
    }
}
