package com.aiceo.ism.ai;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "openai")
public class OpenAiProvider implements AiProvider {
    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public OpenAiProvider(
            RestClient.Builder restClientBuilder,
            @Value("${app.ai.openai.api-key:}") String apiKey,
            @Value("${app.ai.openai.model:gpt-4o-mini}") String model,
            @Value("${app.ai.openai.base-url:https://api.openai.com}") String baseUrl,
            @Value("${app.ai.openai.timeout-seconds:45}") int timeoutSeconds
    ) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)));
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(10, timeoutSeconds)));
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public AiCompletion complete(AiPrompt prompt) {
        if (!available()) {
            return AiCompletion.failure(providerName(), model, "OpenAI provider selected but API key is missing.");
        }
        try {
            Map<String, Object> body = Map.of(
                    "model", model,
                    "response_format", Map.of("type", "json_object"),
                    "messages", List.of(
                            Map.of("role", "system", "content", prompt.systemPrompt()),
                            Map.of("role", "user", "content", prompt.userPrompt())
                    )
            );
            OpenAiChatResponse response = restClient.post()
                    .uri("/v1/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(OpenAiChatResponse.class);
            String output = response == null || response.choices() == null || response.choices().isEmpty()
                    ? ""
                    : response.choices().get(0).message().content();
            if (output == null || output.isBlank()) {
                return AiCompletion.failure(providerName(), model, "OpenAI returned an empty response.");
            }
            return AiCompletion.success(providerName(), model, output);
        } catch (Exception exception) {
            return AiCompletion.failure(providerName(), model, safeMessage(exception));
        }
    }

    @Override
    public String providerName() {
        return "openai";
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public boolean available() {
        return !apiKey.isBlank();
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return "OpenAI request failed.";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }

    private record OpenAiChatResponse(List<Choice> choices) {
    }

    private record Choice(Message message) {
    }

    private record Message(String content) {
    }
}
