package com.aiceo.ism.ai;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "claude")
public class ClaudeAiProvider implements AiProvider {
    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String model;
    private final String anthropicVersion;
    private final int maxTokens;

    public ClaudeAiProvider(
            RestClient.Builder restClientBuilder,
            ObjectMapper objectMapper,
            @Value("${app.ai.claude.api-key:}") String apiKey,
            @Value("${app.ai.claude.model:claude-sonnet-5}") String model,
            @Value("${app.ai.claude.base-url:https://api.anthropic.com}") String baseUrl,
            @Value("${app.ai.claude.version:2023-06-01}") String anthropicVersion,
            @Value("${app.ai.claude.timeout-seconds:150}") int timeoutSeconds,
            @Value("${app.ai.claude.max-tokens:9000}") int maxTokens
    ) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.anthropicVersion = anthropicVersion;
        this.maxTokens = Math.max(256, maxTokens);
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(Math.max(10, timeoutSeconds)));
        requestFactory.setReadTimeout(Duration.ofSeconds(Math.max(60, timeoutSeconds)));
        this.restClient = restClientBuilder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public AiCompletion complete(AiPrompt prompt) {
        if (!available()) {
            return AiCompletion.failure(providerName(), model, "Claude provider selected but Anthropic API key is missing.");
        }
        try {
            Map<String, Object> body = Map.of(
                    "model", model,
                    "max_tokens", maxTokens,
                    "system", prompt.systemPrompt(),
                    "messages", List.of(
                            Map.of("role", "user", "content", prompt.userPrompt())
                    )
            );
            String rawResponse = restClient.post()
                    .uri("/v1/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", anthropicVersion)
                    .accept(MediaType.APPLICATION_JSON)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((request, response) -> {
                        byte[] bytes = response.getBody().readAllBytes();
                        String raw = new String(bytes, StandardCharsets.UTF_8);
                        HttpStatusCode status = response.getStatusCode();
                        if (status.isError()) {
                            throw new IllegalStateException("Claude HTTP " + status.value() + ": " + summarizeRaw(raw));
                        }
                        return raw;
                    });
            String output = extractText(rawResponse);
            if (output.isBlank()) {
                return AiCompletion.failure(providerName(), model, "Claude returned an empty response.");
            }
            return AiCompletion.success(providerName(), model, output);
        } catch (Exception exception) {
            return AiCompletion.failure(providerName(), model, safeMessage(exception));
        }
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
        return !apiKey.isBlank();
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.isBlank()) {
            return "Claude request failed.";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }

    private String summarizeRaw(String value) {
        if (value == null || value.isBlank()) {
            return "empty response body";
        }
        String trimmed = value.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }

    private String extractText(String rawResponse) throws Exception {
        if (rawResponse == null || rawResponse.isBlank()) {
            return "";
        }
        JsonNode root = objectMapper.readTree(rawResponse);
        JsonNode error = root.get("error");
        if (error != null && !error.isNull()) {
            String message = error.path("message").asText("");
            String type = error.path("type").asText("error");
            throw new IllegalStateException("Claude API error " + type + (message.isBlank() ? "" : ": " + message));
        }
        JsonNode content = root.get("content");
        if (content == null || !content.isArray()) {
            return "";
        }
        StringBuilder output = new StringBuilder();
        for (JsonNode block : content) {
            if (block != null && "text".equalsIgnoreCase(block.path("type").asText())) {
                output.append(block.path("text").asText(""));
            }
        }
        return output.toString().trim();
    }
}
