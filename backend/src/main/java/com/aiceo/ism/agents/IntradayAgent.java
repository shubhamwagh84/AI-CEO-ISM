package com.aiceo.ism.agents;

import java.time.OffsetDateTime;

import com.aiceo.ism.candidates.Candidate;

public interface IntradayAgent {
    AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now);
}
