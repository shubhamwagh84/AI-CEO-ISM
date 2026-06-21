package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;

@Component
@Order(10)
public class MarketContextAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        return new AgentSummary(
                "Market Context Agent",
                context.marketContext().marketBias(),
                7,
                context.marketSourceStatus(),
                "Market context is based on " + sourceLabel(context.marketSourceStatus()) + " index and breadth inputs.",
                List.of(
                        "Market bias: " + context.marketContext().marketBias(),
                        "Risk environment: " + context.marketContext().riskEnvironment(),
                        "Preferred side: " + context.marketContext().preferredSide(),
                        "Breadth: " + context.marketContext().breadth()
                ),
                context.marketContext().riskEnvironment().equalsIgnoreCase("High")
                        ? List.of("High market risk environment; reduce trade size.")
                        : List.of("Confirm market context before trade execution."),
                now
        );
    }

    private String sourceLabel(String sourceStatus) {
        if ("live".equalsIgnoreCase(sourceStatus)) {
            return "live Zerodha";
        }
        if ("test-data".equalsIgnoreCase(sourceStatus)) {
            return "test";
        }
        return "unavailable";
    }
}
