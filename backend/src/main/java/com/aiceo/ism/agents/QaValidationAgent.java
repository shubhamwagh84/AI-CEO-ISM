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
                        "Relative volume: " + context.snapshot().relativeVolume() + "x",
                        "Intraday range: " + round(intradayRangePercent(context)) + "%"
        ));
        context.priorAgentSummaries().forEach(agent -> evidence.add(
                agent.agentName() + ": " + agent.signal() + " / " + agent.score() + "/10 / " + agent.sourceStatus()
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
        boolean liveData = isLiveSource(context.marketSourceStatus())
                && isLiveSource(context.snapshotSourceStatus());
        if (!liveData) {
            warnings.add("Live market context or live snapshot data is missing.");
        }
        AgentSummary sectorAgent = agent(context, "Sector Rotation Agent");
        AgentSummary technicalAgent = agent(context, "Technical Analysis Agent");
        AgentSummary volumeLiquidityAgent = agent(context, "Volume & Liquidity Agent");
        boolean sectorConflict = signalContains(sectorAgent, "conflict");
        if (!sectorConflict) {
            sectorConflict = signalContains(sectorAgent, "headwind");
        }
        boolean weakLiquidity = signalContains(volumeLiquidityAgent, "weak")
                || signalContains(volumeLiquidityAgent, "reject")
                || scoreAtOrBelow(volumeLiquidityAgent, 4);
        boolean noVolumeShock = signalContains(volumeLiquidityAgent, "normal volume")
                || scoreAtOrBelow(volumeLiquidityAgent, 5);
        boolean technicalOverextended = signalContains(technicalAgent, "overextended");
        boolean mixedTechnicals = signalContains(technicalAgent, "mixed")
                || scoreAtOrBelow(technicalAgent, 5);

        if (weakLiquidity) {
            warnings.add("Volume & Liquidity Agent found weak or rejected tradability.");
        }
        if (noVolumeShock && ("BUY".equalsIgnoreCase(action) || "SELL".equalsIgnoreCase(action))) {
            warnings.add("Volume & Liquidity Agent does not confirm unusual participation for a directional setup.");
        }
        if (technicalOverextended) {
            warnings.add("Technical Analysis Agent marks the setup as overextended.");
        }
        if (mixedTechnicals) {
            warnings.add("Technical Analysis Agent found mixed or low-quality technical confirmation.");
        }
        if (sectorConflict) {
            warnings.add("Sector Rotation Agent conflicts with the proposed " + action + " setup.");
        }
        if (context.riskScore() <= 4) {
            warnings.add("Risk score is too low for approval.");
        }
        if (intradayRangePercent(context) > 5.0) {
            warnings.add("Intraday range is too wide for clean execution.");
        }
        if (Math.abs(distanceFromVwapPercent(context)) > 4.0) {
            warnings.add("Price is too far from VWAP for a fresh entry.");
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
            case TECHNICAL_VOLUME, UNUSUAL_ACTIVITY, NEWS_CATALYST, RESEARCH_ANNOUNCEMENT,
                    SECTOR_MOMENTUM, SCAN_UNIVERSE, CUSTOM_SYMBOL, MARKET_MOVERS -> true;
            default -> false;
        });
        if (!hasEvidenceSource) {
            warnings.add("Candidate does not have a strong discovery source.");
        }

        boolean hardReject = !liveData
                || context.riskScore() <= 4
                || "AVOID".equalsIgnoreCase(action)
                || weakLiquidity
                || intradayRangePercent(context) > 6.0
                || ("BUY".equalsIgnoreCase(action) && context.snapshot().rsi() > 78)
                || ("SELL".equalsIgnoreCase(action) && context.snapshot().rsi() < 22);
        if (hardReject) {
            return new GuardrailVerdict("Rejected", -3, warnings);
        }

        boolean downgrade = sectorConflict
                || noVolumeShock
                || technicalOverextended
                || mixedTechnicals
                || Math.abs(distanceFromVwapPercent(context)) > 3.0
                || intradayRangePercent(context) > 4.0;
        if (downgrade) {
            return new GuardrailVerdict("Needs Watch", -2, warnings);
        }
        if (hasBlockingWarnings(warnings) || "WATCH".equalsIgnoreCase(action) || context.technicalScore() < 8 || context.volumeScore() < 7) {
            return new GuardrailVerdict("Needs Watch", -1, warnings);
        }
        return new GuardrailVerdict("Approved", 1, List.of("No blocking QA issue found in deterministic guardrail validation."));
    }

    private AgentSummary agent(IntradayAgentContext context, String agentName) {
        return context.priorAgentSummaries().stream()
                .filter(agent -> agentName.equalsIgnoreCase(agent.agentName()))
                .findFirst()
                .orElse(null);
    }

    private boolean signalContains(AgentSummary agent, String text) {
        return agent != null && agent.signal() != null && agent.signal().toLowerCase().contains(text.toLowerCase());
    }

    private boolean isUnavailable(AgentSummary agent) {
        return agent != null && "unavailable".equalsIgnoreCase(agent.sourceStatus());
    }

    private boolean isLiveSource(String sourceStatus) {
        return sourceStatus != null && sourceStatus.toLowerCase().startsWith("live");
    }

    private boolean scoreAtOrBelow(AgentSummary agent, int threshold) {
        return agent != null && agent.score() <= threshold;
    }

    private boolean conflictsWithAction(String action, AgentSummary agent) {
        if (agent == null || isUnavailable(agent) || agent.signal() == null) {
            return false;
        }
        String signal = agent.signal().toLowerCase();
        if ("BUY".equalsIgnoreCase(action)) {
            return signal.contains("bearish") || signal.contains("short buildup") || signal.contains("call writing") || signal.contains("conflict");
        }
        if ("SELL".equalsIgnoreCase(action)) {
            return signal.contains("bullish") || signal.contains("long buildup") || signal.contains("put writing") || signal.contains("conflict");
        }
        return signal.contains("conflict");
    }

    private boolean hasBlockingWarnings(List<String> warnings) {
        return warnings.stream().anyMatch(warning -> {
            String normalized = warning == null ? "" : warning.toLowerCase();
            return normalized.contains("missing")
                    || normalized.contains("too low for approval")
                    || normalized.contains("weak or rejected tradability")
                    || normalized.contains("too wide")
                    || normalized.contains("too far from vwap")
                    || normalized.contains("conflicts with the proposed")
                    || normalized.contains("overextended")
                    || normalized.contains("mixed or low-quality");
        });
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

    private double intradayRangePercent(IntradayAgentContext context) {
        if (context.snapshot().currentPrice() == 0) {
            return 0;
        }
        return ((context.snapshot().high() - context.snapshot().low()) / context.snapshot().currentPrice()) * 100;
    }

    private double distanceFromVwapPercent(IntradayAgentContext context) {
        if (context.snapshot().vwap() == 0) {
            return 0;
        }
        return ((context.snapshot().currentPrice() - context.snapshot().vwap()) / context.snapshot().vwap()) * 100;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record GuardrailVerdict(String signal, int scoreAdjustment, List<String> warnings) {
    }
}
