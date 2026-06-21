package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.signals.SocialSignalResponse;
import com.aiceo.ism.signals.SocialSignalService;

@Component
@Order(60)
public class SocialSentimentAgent implements IntradayAgent {
    private final SocialSignalService socialSignalService;

    public SocialSentimentAgent(SocialSignalService socialSignalService) {
        this.socialSignalService = socialSignalService;
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        boolean hasBuzz = candidate.sources().contains(CandidateSource.SOCIAL_BUZZ);
        SocialSignalResponse signal = socialSignalService.signal(candidate.stock().symbol());
        boolean hasCollectedSignal = signal != null && !"unavailable".equalsIgnoreCase(signal.sourceStatus());
        return new AgentSummary(
                "Social Sentiment Agent",
                hasCollectedSignal ? signal.hypeLevel() : "Low Hype",
                socialScore(hasBuzz, signal),
                hasCollectedSignal ? signal.sourceStatus() : "unavailable",
                hasCollectedSignal
                        ? signal.summary()
                        : "No approved social sentiment source promoted this stock.",
                hasBuzz
                        ? List.of("Candidate includes SOCIAL_BUZZ source.", "Sentiment score contribution is intentionally capped.", "Signal: " + signal.sentiment())
                        : hasCollectedSignal
                        ? List.of("Social sentiment checked as supporting evidence.", "Signal: " + signal.sentiment(), "Freshness: " + signal.freshness())
                        : List.of("No meaningful social buzz source attached to this candidate."),
                hasCollectedSignal
                        ? List.of("Social hype can reverse quickly; do not trade from sentiment alone.")
                        : List.of("Approved social sentiment source is not configured or did not promote this candidate."),
                now
        );
    }

    private int socialScore(boolean hasBuzz, SocialSignalResponse signal) {
        if (signal == null || "unavailable".equalsIgnoreCase(signal.sourceStatus())) {
            return 4;
        }
        if ("stale-public-social".equalsIgnoreCase(signal.sourceStatus())) {
            return 3;
        }
        if (hasBuzz && "Positive".equalsIgnoreCase(signal.sentiment())) {
            return 6;
        }
        if ("Negative".equalsIgnoreCase(signal.sentiment())) {
            return 3;
        }
        return 5;
    }
}
