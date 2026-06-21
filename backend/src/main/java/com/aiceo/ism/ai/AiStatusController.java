package com.aiceo.ism.ai;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
public class AiStatusController {
    private final AiReasoningService aiReasoningService;
    private final boolean ceoEnabled;
    private final boolean newsEnabled;
    private final boolean researchEnabled;
    private final boolean qaEnabled;

    public AiStatusController(
            AiReasoningService aiReasoningService,
            @Value("${app.ai.ceo.enabled:true}") boolean ceoEnabled,
            @Value("${app.ai.news.enabled:true}") boolean newsEnabled,
            @Value("${app.ai.research.enabled:true}") boolean researchEnabled,
            @Value("${app.ai.qa.enabled:true}") boolean qaEnabled
    ) {
        this.aiReasoningService = aiReasoningService;
        this.ceoEnabled = ceoEnabled;
        this.newsEnabled = newsEnabled;
        this.researchEnabled = researchEnabled;
        this.qaEnabled = qaEnabled;
    }

    @GetMapping("/status")
    AiProviderStatus status() {
        boolean available = aiReasoningService.available();
        return new AiProviderStatus(
                aiReasoningService.providerName(),
                aiReasoningService.model(),
                available,
                enabledAgents(),
                available
                        ? "AI provider is available. CEO, News, Research, and QA can use AI reasoning where enabled."
                        : "AI provider is not available. The scanner is using deterministic fallback logic.",
                OffsetDateTime.now()
        );
    }

    private List<String> enabledAgents() {
        java.util.ArrayList<String> agents = new java.util.ArrayList<>();
        if (ceoEnabled) {
            agents.add("CEO Agent");
        }
        if (newsEnabled) {
            agents.add("News Agent");
        }
        if (researchEnabled) {
            agents.add("Research Agent");
        }
        if (qaEnabled) {
            agents.add("QA / Validation Agent");
        }
        return agents;
    }
}
