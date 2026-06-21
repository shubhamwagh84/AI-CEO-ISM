package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.ai.AiAgentAnalysis;
import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.candidates.Candidate;

@Component
@Order(80)
public class QaValidationAgent implements IntradayAgent {
    private final AiReasoningService aiReasoningService;

    public QaValidationAgent(AiReasoningService aiReasoningService) {
        this.aiReasoningService = aiReasoningService;
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        AiAgentAnalysis aiAnalysis = aiReasoningService.validateQa(candidate, context).orElse(null);
        GuardrailVerdict guardrail = guardrailVerdict(candidate, context);
        String aiSignal = aiAnalysis == null ? context.qaStatus() : aiAnalysis.signal();
        String finalSignal = stricterSignal(guardrail.signal(), aiSignal);
        return new AgentSummary(
                "QA / Validation Agent",
                finalSignal,
                clamp(score(finalSignal, guardrail.scoreAdjustment()) + (aiAnalysis == null ? 0 : Math.min(0, aiAnalysis.scoreAdjustment()))),
                aiAnalysis == null ? "deterministic-guardrail" : "ai-validated-guardrail",
                summary(finalSignal, guardrail, aiAnalysis),
                evidence(context, aiAnalysis),
                warnings(guardrail, aiAnalysis),
                now
        );
    }

    private List<String> evidence(IntradayAgentContext context, AiAgentAnalysis aiAnalysis) {
        java.util.ArrayList<String> evidence = new java.util.ArrayList<>(List.of(
                        "Final action: " + context.action(),
                        "QA status: " + context.qaStatus(),
                        "Technical score: " + context.technicalScore() + "/10",
                        "Volume score: " + context.volumeScore() + "/10",
                        "Risk score: " + context.riskScore() + "/10",
                        "Market source: " + context.marketSourceStatus(),
                        "Snapshot source: " + context.snapshotSourceStatus(),
                        "Current price: " + context.snapshot().currentPrice(),
                        "VWAP: " + context.snapshot().vwap(),
                        "EMA9: " + context.snapshot().ema9(),
                        "EMA20: " + context.snapshot().ema20(),
                        "RSI: " + context.snapshot().rsi(),
                        "Relative volume: " + context.snapshot().relativeVolume() + "x"
        ));
        if (aiAnalysis != null) {
            evidence.add("AI reasoning provider: " + aiReasoningService.providerName() + " / " + aiReasoningService.model());
            evidence.addAll(aiAnalysis.evidence());
        }
        return evidence;
    }

    private GuardrailVerdict guardrailVerdict(Candidate candidate, IntradayAgentContext context) {
        List<String> warnings = new ArrayList<>();
        String action = context.action();
        boolean liveData = "live".equalsIgnoreCase(context.marketSourceStatus())
                && "live".equalsIgnoreCase(context.snapshotSourceStatus());
        if (!liveData) {
            warnings.add("Live market context or live snapshot data is missing.");
        }
        if (context.riskScore() <= 4) {
            warnings.add("Risk score is too low for approval.");
        }
        if (context.volumeScore() < 7) {
            warnings.add("Volume confirmation is weak for an intraday opportunity.");
        }
        if ("BUY".equalsIgnoreCase(action)) {
            if (context.snapshot().currentPrice() <= context.snapshot().vwap()) {
                warnings.add("BUY setup is not above VWAP.");
            }
            if (context.snapshot().ema9() <= context.snapshot().ema20()) {
                warnings.add("BUY setup lacks EMA9 > EMA20 trend confirmation.");
            }
            if (context.snapshot().currentPrice() < context.snapshot().ema9()) {
                warnings.add("BUY setup price is below EMA9, so immediate momentum is incomplete.");
            }
            if (context.snapshot().rsi() > 72) {
                warnings.add("BUY setup RSI is overextended.");
            }
        }
        if ("SELL".equalsIgnoreCase(action)) {
            if (context.snapshot().currentPrice() >= context.snapshot().vwap()) {
                warnings.add("SELL setup is not below VWAP.");
            }
            if (context.snapshot().ema9() >= context.snapshot().ema20()) {
                warnings.add("SELL setup lacks EMA9 < EMA20 trend confirmation.");
            }
            if (context.snapshot().currentPrice() > context.snapshot().ema9()) {
                warnings.add("SELL setup price is above EMA9, so downside momentum is incomplete.");
            }
            if (context.snapshot().rsi() < 28) {
                warnings.add("SELL setup RSI is already stretched to the downside.");
            }
        }
        boolean hasEvidenceSource = candidate.sources().stream().anyMatch(source -> switch (source) {
            case TECHNICAL_VOLUME, UNUSUAL_ACTIVITY, NEWS_CATALYST, RESEARCH_ANNOUNCEMENT, SECTOR_MOMENTUM -> true;
            default -> false;
        });
        if (!hasEvidenceSource) {
            warnings.add("Candidate does not have a strong discovery source.");
        }
        if (!liveData || context.riskScore() <= 4 || "AVOID".equalsIgnoreCase(action)) {
            return new GuardrailVerdict("Rejected", -3, warnings);
        }
        if (!warnings.isEmpty() || "WATCH".equalsIgnoreCase(action) || context.technicalScore() < 8 || context.volumeScore() < 7) {
            return new GuardrailVerdict("Needs Watch", -1, warnings);
        }
        return new GuardrailVerdict("Approved", 1, List.of("No blocking QA issue found in deterministic guardrail validation."));
    }

    private String stricterSignal(String guardrailSignal, String aiSignal) {
        return rank(guardrailSignal) <= rank(aiSignal) ? guardrailSignal : normalizeSignal(aiSignal);
    }

    private int rank(String signal) {
        return switch (normalizeSignal(signal)) {
            case "Rejected" -> 0;
            case "Needs Watch" -> 1;
            case "Approved" -> 2;
            default -> 1;
        };
    }

    private String normalizeSignal(String signal) {
        if (signal == null) {
            return "Needs Watch";
        }
        String normalized = signal.toLowerCase();
        if (normalized.contains("reject")) {
            return "Rejected";
        }
        if (normalized.contains("approve")) {
            return "Approved";
        }
        return "Needs Watch";
    }

    private int score(String signal, int guardrailAdjustment) {
        return switch (normalizeSignal(signal)) {
            case "Approved" -> 8 + guardrailAdjustment;
            case "Rejected" -> 3 + guardrailAdjustment;
            default -> 6 + guardrailAdjustment;
        };
    }

    private String summary(String finalSignal, GuardrailVerdict guardrail, AiAgentAnalysis aiAnalysis) {
        if (aiAnalysis != null && "Approved".equalsIgnoreCase(finalSignal) && guardrail.warnings().isEmpty()) {
            return aiAnalysis.summary();
        }
        if ("Rejected".equalsIgnoreCase(finalSignal)) {
            return "QA rejected the setup because one or more live-data, risk, or technical guardrails failed.";
        }
        if ("Needs Watch".equalsIgnoreCase(finalSignal)) {
            return "QA kept the setup on watch because confirmation is incomplete or caution flags remain.";
        }
        return "QA approved the setup after deterministic guardrail validation.";
    }

    private List<String> warnings(GuardrailVerdict guardrail, AiAgentAnalysis aiAnalysis) {
        List<String> warnings = new ArrayList<>(guardrail.warnings());
        if (aiAnalysis != null && !aiAnalysis.warnings().isEmpty()) {
            warnings.addAll(aiAnalysis.warnings());
        }
        return warnings;
    }

    private int clamp(int score) {
        return Math.max(0, Math.min(10, score));
    }

    private record GuardrailVerdict(String signal, int scoreAdjustment, List<String> warnings) {
    }
}
