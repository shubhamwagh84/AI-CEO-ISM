package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.aiceo.ism.candidates.Candidate;

@Service
public class IntradayAgentEngine {
    private final List<IntradayAgent> agents;

    public IntradayAgentEngine(List<IntradayAgent> agents) {
        this.agents = agents;
    }

    public List<AgentSummary> analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        return agents.stream()
                .map(agent -> agent.analyze(candidate, context, now))
                .toList();
    }
}
