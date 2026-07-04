package com.aiceo.ism.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aiceo.ism.agents.AgentSummary;

class ConfidenceEngineServiceTest {
    private final OffsetDateTime now = OffsetDateTime.now();

    @Test
    void capsRejectedOpportunityAtAvoid() {
        IntradayDecision decision = decision(90, "Rejected");
        List<AgentSummary> agents = List.of(agent("Technical Analysis Agent", 10, "live"),
                agent("Volume & Liquidity Agent", 10, "live"), agent("Risk Management Agent", 9, "live"),
                new AgentSummary("QA / Validation Agent", "Rejected", 2, "deterministic", "Rejected", List.of(), List.of(), now));

        ConfidenceEngineService.ConfidenceResult result = new ConfidenceEngineService().score(decision, agents, now);

        assertThat(result.score()).isLessThanOrEqualTo(44);
        assertThat(result.band()).isEqualTo("Avoid");
    }

    @Test
    void skipsUnavailableInstitutionalAndOptionsEvidence() {
        IntradayDecision decision = decision(75, "Approved");
        List<AgentSummary> complete = baseAgents("configured");
        List<AgentSummary> missing = baseAgents("unavailable");

        int completeScore = new ConfidenceEngineService().score(decision, complete, now).score();
        int missingScore = new ConfidenceEngineService().score(decision, missing, now).score();

        assertThat(missingScore).isGreaterThanOrEqualTo(completeScore);
    }

    private List<AgentSummary> baseAgents(String optionalStatus) {
        return List.of(agent("Technical Analysis Agent", 8, "live"), agent("Volume & Liquidity Agent", 8, "live"),
                agent("Risk Management Agent", 7, "live"), agent("Institutional Flow Agent", 5, optionalStatus),
                agent("Options Data Agent", 5, optionalStatus),
                new AgentSummary("QA / Validation Agent", "Approved", 8, "deterministic", "Approved", List.of(), List.of(), now));
    }

    private AgentSummary agent(String name, int score, String status) {
        return new AgentSummary(name, "Neutral", score, status, "summary", List.of(), List.of(), now);
    }

    private IntradayDecision decision(int confidence, String qaStatus) {
        return new IntradayDecision("BUY", confidence, "Medium", qaStatus, "reason",
                100, 102, 104, 98, 2.0, "Small", 9, 9, 7);
    }
}
