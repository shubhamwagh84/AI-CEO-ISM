package com.aiceo.ism.aiagent;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/ai-agent")
public class AiIntradayAgentController {
    private final AiIntradayAgentService aiIntradayAgentService;
    private final AiIntradayAgentHistoryService historyService;
    private final ObjectMapper objectMapper;

    public AiIntradayAgentController(AiIntradayAgentService aiIntradayAgentService,
                                     AiIntradayAgentHistoryService historyService,
                                     ObjectMapper objectMapper) {
        this.aiIntradayAgentService = aiIntradayAgentService;
        this.historyService = historyService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/history")
    AiIntradayAgentHistoryResponse history(@RequestParam(name = "limit", defaultValue = "20") int limit) {
        return historyService.snapshot(limit);
    }

    @PostMapping(value = "/analyze", consumes = MediaType.ALL_VALUE)
    AiIntradayAgentResponse analyze(@RequestBody(required = false) String body) {
        return aiIntradayAgentService.analyze(parseRequest(body));
    }

    @PostMapping(value = "/search", consumes = MediaType.ALL_VALUE)
    AiIntradayAgentResponse search(@RequestBody(required = false) String body) {
        return aiIntradayAgentService.search(parseRequest(body));
    }

    private AiIntradayAgentRequest parseRequest(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String trimmed = body.trim();
        try {
            return objectMapper.readValue(trimmed, AiIntradayAgentRequest.class);
        } catch (Exception ignored) {
        }
        try {
            String nestedJson = objectMapper.readValue(trimmed, String.class);
            if (nestedJson != null && nestedJson.trim().startsWith("{")) {
                return objectMapper.readValue(nestedJson.trim(), AiIntradayAgentRequest.class);
            }
        } catch (Exception ignored) {
        }
        if (trimmed.contains("=")) {
            return fromFormBody(trimmed);
        }
        return new AiIntradayAgentRequest(trimmed, null, null, null, null, null, null, null, null, null);
    }

    private AiIntradayAgentRequest fromFormBody(String body) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            if (pair.isBlank()) continue;
            String[] parts = pair.split("=", 2);
            String key = decode(parts[0]);
            String value = parts.length > 1 ? decode(parts[1]) : "";
            values.put(key, value);
        }
        return new AiIntradayAgentRequest(
                values.getOrDefault("command", ""),
                bool(values.get("includeNifty")),
                bool(values.get("includeBulkDeals")),
                bool(values.get("includeBlockDeals")),
                bool(values.get("includeFnoStocks")),
                bool(values.get("includeTopGainers")),
                bool(values.get("includeTopLosers")),
                bool(values.get("includeVolumeShockers")),
                bool(values.get("includeTopVolume")),
                bool(values.get("includeOiStocks"))
        );
    }

    private Boolean bool(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return "true".equalsIgnoreCase(value)
                || "1".equals(value)
                || "on".equalsIgnoreCase(value)
                || "yes".equalsIgnoreCase(value);
    }

    private String decode(String value) {
        return URLDecoder.decode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
