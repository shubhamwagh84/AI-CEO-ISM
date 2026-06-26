package com.aiceo.ism.agents;

import java.time.OffsetDateTime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.signals.InstitutionalFlowSignalService;

@Component
@ConditionalOnProperty(name = "app.agents.institutional-flow.enabled", havingValue = "true")
@Order(70)
public class InstitutionalFlowAgent implements IntradayAgent {
    private final InstitutionalFlowSignalService institutionalFlowSignalService;

    public InstitutionalFlowAgent(InstitutionalFlowSignalService institutionalFlowSignalService) {
        this.institutionalFlowSignalService = institutionalFlowSignalService;
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        InstitutionalFlowSignalService.InstitutionalFlowSignal signal = institutionalFlowSignalService.signal(
                candidate.stock().symbol(),
                candidate.stock().companyName()
        );
        return new AgentSummary(
                "Institutional Flow Agent",
                signal.signal(),
                signal.score(),
                signal.sourceStatus(),
                signal.summary(),
                signal.evidence(),
                signal.warnings(),
                signal.sourceItems(),
                now
        );
    }
}
