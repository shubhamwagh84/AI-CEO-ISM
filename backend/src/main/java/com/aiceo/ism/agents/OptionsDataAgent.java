package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.signals.OptionsDataSignalService;

@Component
@Order(75)
public class OptionsDataAgent implements IntradayAgent {
    private final OptionsDataSignalService optionsDataSignalService;

    public OptionsDataAgent(OptionsDataSignalService optionsDataSignalService) {
        this.optionsDataSignalService = optionsDataSignalService;
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        OptionsDataSignalService.OptionsSignal signal = optionsDataSignalService.signal(
                candidate.stock().symbol(), context.action(), context.snapshot().currentPrice());
        return new AgentSummary(
                "Options Data Agent",
                signal.signal(), signal.score(), signal.sourceStatus(), signal.summary(),
                signal.evidence(), signal.warnings(),
                now
        );
    }
}
