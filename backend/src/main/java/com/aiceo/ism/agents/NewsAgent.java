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
import com.aiceo.ism.signals.NewsSignalResponse;
import com.aiceo.ism.signals.NewsSignalService;
import com.aiceo.ism.signals.SourceItem;

@Component
@Order(50)
public class NewsAgent implements IntradayAgent {
    private final NewsSignalService newsSignalService;
    private final AiReasoningService aiReasoningService;

    public NewsAgent(NewsSignalService newsSignalService, AiReasoningService aiReasoningService) {
        this.newsSignalService = newsSignalService;
        this.aiReasoningService = aiReasoningService;
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        boolean hasNewsCatalyst = candidate.sources().contains(CandidateSource.NEWS_CATALYST);
        NewsSignalResponse signal = newsSignalService.signal(candidate.stock().symbol(), candidate.stock().companyName());
        AiAgentAnalysis aiAnalysis = signal == null ? null : aiReasoningService.analyzeNews(candidate, signal).orElse(null);
        return new AgentSummary(
                "News Agent",
                aiAnalysis == null ? signal == null ? "Neutral" : signal.sentiment() : aiAnalysis.signal(),
                signal == null ? 5 : clamp(score(signal) + (aiAnalysis == null ? 0 : aiAnalysis.scoreAdjustment())),
                signal == null ? "unavailable" : signal.sourceStatus(),
                aiAnalysis != null
                        ? aiAnalysis.summary()
                        : signal != null && !signal.items().isEmpty()
                        ? signal.summary()
                        : "No symbol-matched public news evidence was collected for this stock.",
                signal != null && !signal.items().isEmpty()
                        ? evidence(signal, candidate, aiAnalysis)
                        : List.of(hasNewsCatalyst ? "Candidate entered through NEWS_CATALYST, but no source item is currently available." : "No active news catalyst source attached to this candidate."),
                signal != null && !signal.items().isEmpty()
                        ? warnings(signal, aiAnalysis)
                        : List.of("No collected news evidence; AI will not invent a catalyst."),
                signal == null ? List.of() : signal.items(),
                now
        );
    }

    private int score(NewsSignalResponse signal) {
        if ("Positive".equalsIgnoreCase(signal.sentiment())) {
            return 8;
        }
        if ("Negative".equalsIgnoreCase(signal.sentiment())) {
            return 3;
        }
        if ("stale-public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return 4;
        }
        return "public-rss".equalsIgnoreCase(signal.sourceStatus()) ? 6 : 5;
    }

    private List<String> evidence(NewsSignalResponse signal, Candidate candidate, AiAgentAnalysis aiAnalysis) {
        List<String> sourceEvidence = signal.items().stream()
                .limit(3)
                .map(this::sourceLine)
                .toList();
        List<String> evidence = new ArrayList<>();
        if (candidate.sources().contains(CandidateSource.NEWS_CATALYST)) {
            evidence.add("Candidate includes NEWS_CATALYST source.");
        } else {
            evidence.add("News was checked as supporting evidence, not the primary discovery source.");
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

    private List<String> warnings(NewsSignalResponse signal, AiAgentAnalysis aiAnalysis) {
        if (aiAnalysis != null && !aiAnalysis.warnings().isEmpty()) {
            return aiAnalysis.warnings();
        }
        if ("public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return List.of("Public RSS news needs manual source-quality confirmation before trading.");
        }
        if ("stale-public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return List.of("Only stale public RSS news was collected; do not treat this as today's catalyst.");
        }
        return List.of("News catalyst needs price and volume confirmation before action.");
    }

    private int clamp(int score) {
        return Math.max(0, Math.min(10, score));
    }
}
