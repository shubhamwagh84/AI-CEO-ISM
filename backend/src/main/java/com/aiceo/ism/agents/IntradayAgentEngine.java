package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiRunContext;
import com.aiceo.ism.candidates.Candidate;

@Service
public class IntradayAgentEngine {
    private final List<IntradayAgent> agents;
    private final AiRunContext aiRunContext;

    public IntradayAgentEngine(List<IntradayAgent> agents, AiRunContext aiRunContext) {
        this.agents = agents;
        this.aiRunContext = aiRunContext;
    }

    public List<AgentSummary> analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        String scanId = aiRunContext.scanId();
        List<IntradayAgent> independentAgents = agents.stream()
                .filter(agent -> !isQaAgent(agent))
                .toList();
        List<CompletableFuture<AgentSummary>> futures = independentAgents.stream()
                .map(agent -> CompletableFuture.supplyAsync(() -> analyzeWithScanContext(agent, candidate, context, now, scanId)))
                .toList();
        List<AgentSummary> summaries = new ArrayList<>(futures.stream()
                .map(CompletableFuture::join)
                .toList());
        agents.stream()
                .filter(this::isQaAgent)
                .forEach(agent -> summaries.add(agent.analyze(candidate, context.withPriorAgentSummaries(summaries), now)));
        return summaries;
    }

    private AgentSummary analyzeWithScanContext(
            IntradayAgent agent,
            Candidate candidate,
            IntradayAgentContext context,
            OffsetDateTime now,
            String scanId
    ) {
        if (scanId != null && !scanId.isBlank()) {
            aiRunContext.setScanId(scanId);
        }
        try {
            return agent.analyze(candidate, context, now);
        } finally {
            aiRunContext.clear();
        }
    }

    private boolean isQaAgent(IntradayAgent agent) {
        return agent instanceof QaValidationAgent;
    }
}
