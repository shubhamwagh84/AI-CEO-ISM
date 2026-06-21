package com.aiceo.ism.common;

import java.time.OffsetDateTime;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class HealthController {
    @GetMapping("/health")
    Map<String, Object> health(@Value("${app.market-data-provider}") String provider) {
        return Map.of(
                "status", "ok",
                "service", "ai-ceo-ism-backend",
                "marketDataProvider", provider,
                "timestamp", OffsetDateTime.now().toString()
        );
    }
}
