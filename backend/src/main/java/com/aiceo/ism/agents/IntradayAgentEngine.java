package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.springframework.stereotype.Service;

import com.aiceo.ism.candidates.Candidate;

@Service
public class IntradayAgentEngine {
    private final List<IntradayAgent> agents;

    public IntradayAgentEngine(List<IntradayAgent> agents) {
        this.agents = agents;
    }

    public List<AgentSummary> analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        List<IntradayAgent> independentAgents = agents.stream()
                .filter(agent -> !isQaAgent(agent))
                .toList();
        List<CompletableFuture<AgentSummary>> futures = independentAgents.stream()
                .map(agent -> CompletableFuture.supplyAsync(() -> agent.analyze(candidate, context, now)))
                .toList();
        List<AgentSummary> summaries = new ArrayList<>(futures.stream()
                .map(CompletableFuture::join)
                .toList());
        agents.stream()
                .filter(this::isQaAgent)
                .forEach(agent -> summaries.add(agent.analyze(candidate, context.withPriorAgentSummaries(summaries), now)));
        return summaries;
    }

    private boolean isQaAgent(IntradayAgent agent) {
        return agent instanceof QaValidationAgent;
    }
}
