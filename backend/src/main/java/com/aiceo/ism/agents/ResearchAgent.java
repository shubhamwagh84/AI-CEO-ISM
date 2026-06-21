package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.ai.AiAgentAnalysis;
import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.signals.ResearchSignalResponse;
import com.aiceo.ism.signals.ResearchSignalService;
import com.aiceo.ism.signals.SourceItem;

@Component
@Order(40)
public class ResearchAgent implements IntradayAgent {
    private final ResearchSignalService researchSignalService;
    private final AiReasoningService aiReasoningService;

    public ResearchAgent(ResearchSignalService researchSignalService, AiReasoningService aiReasoningService) {
        this.researchSignalService = researchSignalService;
        this.aiReasoningService = aiReasoningService;
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        boolean hasAnnouncement = candidate.sources().contains(CandidateSource.RESEARCH_ANNOUNCEMENT);
        ResearchSignalResponse signal = researchSignalService.signal(candidate.stock().symbol(), candidate.stock().companyName());
        AiAgentAnalysis aiAnalysis = signal == null ? null : aiReasoningService.analyzeResearch(candidate, signal).orElse(null);
        return new AgentSummary(
                "Research Agent",
                aiAnalysis == null ? signal == null ? "Neutral" : signal.researchBias() : aiAnalysis.signal(),
                signal == null ? 5 : clamp(score(signal) + (aiAnalysis == null ? 0 : aiAnalysis.scoreAdjustment())),
                signal == null ? "unavailable" : signal.sourceStatus(),
                aiAnalysis != null
                        ? aiAnalysis.summary()
                        : signal != null
                        ? signal.summary()
                        : "No research source check was available for this stock.",
                signal != null
                        ? evidence(signal, candidate, aiAnalysis)
                        : List.of("No research announcement source attached to this candidate."),
                signal != null
                        ? warnings(signal, aiAnalysis)
                        : List.of("No collected research evidence; AI will not invent a catalyst."),
                signal == null ? List.of() : signal.items(),
                now
        );
    }

    private int score(ResearchSignalResponse signal) {
        if ("Positive".equalsIgnoreCase(signal.researchBias())) {
            return 8;
        }
        if ("Negative".equalsIgnoreCase(signal.researchBias())) {
            return 3;
        }
        if ("stale-public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return 4;
        }
        return "official-link".equalsIgnoreCase(signal.sourceStatus()) ? 6 : 5;
    }

    private List<String> evidence(ResearchSignalResponse signal, Candidate candidate, AiAgentAnalysis aiAnalysis) {
        List<String> sourceEvidence = signal.items().stream()
                .limit(3)
                .map(this::sourceLine)
                .toList();
        List<String> evidence = new ArrayList<>();
        if (candidate.sources().contains(CandidateSource.RESEARCH_ANNOUNCEMENT)) {
            evidence.add("Candidate includes RESEARCH_ANNOUNCEMENT source.");
        } else {
            evidence.add("Research was checked as supporting evidence, not the primary discovery source.");
        }
        evidence.add("Candidate reasons: " + String.join("; ", candidate.reasons()));
        evidence.addAll(sourceEvidence);
        if (aiAnalysis != null) {
            evidence.add("AI reasoning provider: " + aiReasoningService.providerName() + " / " + aiReasoningService.model());
            evidence.addAll(aiAnalysis.evidence());
        }
        return evidence;
    }

    private String sourceLine(SourceItem item) {
        return item.sourceName() + ": " + item.title() + " (" + item.freshness() + ")";
    }

    private List<String> warnings(ResearchSignalResponse signal, AiAgentAnalysis aiAnalysis) {
        if (aiAnalysis != null && !aiAnalysis.warnings().isEmpty()) {
            return aiAnalysis.warnings();
        }
        if ("official-link".equalsIgnoreCase(signal.sourceStatus())) {
            return List.of("Official verification links are available, but the filing content has not been automatically ingested yet.");
        }
        if ("stale-public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return List.of("Only stale research/announcement context was collected; do not treat this as today's catalyst.");
        }
        return List.of("Confirm official announcement details before trading.");
    }

    private int clamp(int score) {
        return Math.max(0, Math.min(10, score));
    }
}
