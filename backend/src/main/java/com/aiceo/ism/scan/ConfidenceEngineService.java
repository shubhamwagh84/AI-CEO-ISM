package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.AgentSummary;

@Service
public class ConfidenceEngineService {
    private static final Map<String, Integer> WEIGHTS = Map.ofEntries(
            Map.entry("Technical Analysis Agent", 37),
            Map.entry("Volume & Liquidity Agent", 35),
            Map.entry("Risk Management Agent", 15),
            Map.entry("Sector Rotation Agent", 6),
            Map.entry("Catalyst Agent", 5),
            Map.entry("Institutional Flow Agent", 8),
            Map.entry("Options Data Agent", 4),
            Map.entry("Market Context Agent", 2)
    );

    public ConfidenceResult score(IntradayDecision decision, List<AgentSummary> agents, OffsetDateTime now) {
        Map<String, Integer> contributions = new LinkedHashMap<>();
        List<WeightedAgent> weightedAgents = new ArrayList<>();
        int weightedScore = 0;
        int weightTotal = 0;
        for (AgentSummary agent : agents) {
            Integer weight = weightFor(agent);
            if (weight == null) {
                continue;
            }
            int agentScore = clampAgentScore(agent.score());
            int weightedContribution = agentScore * weight;
            int displayContribution = Math.round((float) weightedContribution / 10);
            contributions.put(agent.agentName(), displayContribution);
            weightedAgents.add(new WeightedAgent(agent.agentName(), agent.signal(), agentScore, weight, displayContribution, agent.sourceStatus()));
            weightedScore += weightedContribution;
            weightTotal += weight;
        }

        int weightedConfidence = weightTotal == 0 ? decision.confidence() : Math.round((float) weightedScore / weightTotal * 10);
        int blendedConfidence = Math.round((weightedConfidence * 0.8f) + (decision.confidence() * 0.2f));
        int qaAdjustment = qaAdjustment(agents);
        int missingDataPenalty = missingDataPenalty(agents);
        int weakSignalPenalty = weakSignalPenalty(agents);
        int preCapConfidence = blendedConfidence + qaAdjustment - missingDataPenalty - weakSignalPenalty;
        QaCap qaCap = qaCap(preCapConfidence, agents, decision);
        int confidence = Math.max(0, Math.min(100, qaCap.score()));

        String band = band(confidence, qaSignal(agents, decision.qaStatus()));
        AgentSummary summary = new AgentSummary(
                "Confidence Engine",
                band,
                Math.round(confidence / 10.0f),
                "deterministic",
                summary(confidence, band, weightedConfidence, blendedConfidence, qaAdjustment, missingDataPenalty, weakSignalPenalty, qaCap),
                evidence(contributions, weightedAgents, confidence, band, weightedConfidence, blendedConfidence, qaAdjustment, missingDataPenalty, weakSignalPenalty, qaCap),
                warnings(agents, weakSignalPenalty, qaCap),
                now
        );
        return new ConfidenceResult(confidence, band, summary);
    }

    private int qaAdjustment(List<AgentSummary> agents) {
        String signal = qaSignal(agents, "");
        if ("Approved".equals(signal)) {
            return 3;
        }
        if ("Rejected".equals(signal)) {
            return -18;
        }
        return -4;
    }

    private int missingDataPenalty(List<AgentSummary> agents) {
        int penalty = 0;
        for (AgentSummary agent : agents) {
            if (!"unavailable".equalsIgnoreCase(agent.sourceStatus())) {
                continue;
            }
            if (weightFor(agent) != null) {
                penalty += 2;
            }
        }
        for (AgentSummary agent : agents) {
            if (agent.sourceStatus().toLowerCase().contains("stale")) {
                penalty += 3;
            }
        }
        return penalty;
    }

    private Integer weightFor(AgentSummary agent) {
        Integer weight = WEIGHTS.get(agent.agentName());
        if (weight == null) {
            return null;
        }
        if ("Institutional Flow Agent".equals(agent.agentName()) && skipInstitutionalWeight(agent)) {
            return null;
        }
        if ("Options Data Agent".equals(agent.agentName()) && skipOptionalWeight(agent)) {
            return null;
        }
        return weight;
    }

    private boolean skipInstitutionalWeight(AgentSummary agent) {
        return skipOptionalWeight(agent)
                || "official-link".equalsIgnoreCase(agent.sourceStatus());
    }

    private boolean skipOptionalWeight(AgentSummary agent) {
        String status = agent.sourceStatus() == null ? "" : agent.sourceStatus().toLowerCase();
        String signal = agent.signal() == null ? "" : agent.signal().toLowerCase();
        return status.equals("not-applicable")
                || status.equals("unavailable")
                || signal.contains("verification needed")
                || signal.contains("not applicable");
    }

    private int weakSignalPenalty(List<AgentSummary> agents) {
        int penalty = 0;
        for (AgentSummary agent : agents) {
            String name = agent.agentName();
            String signal = agent.signal() == null ? "" : agent.signal().toLowerCase();
            if ("Volume & Liquidity Agent".equals(name)
                    && (agent.score() <= 5 || signal.contains("weak") || signal.contains("reject") || signal.contains("normal volume"))) {
                penalty += 8;
            }
            if ("Technical Analysis Agent".equals(name) && (agent.score() <= 5 || signal.contains("mixed") || signal.contains("overextended"))) {
                penalty += 6;
            }
            if ("Sector Rotation Agent".equals(name) && (signal.contains("headwind") || signal.contains("conflict"))) {
                penalty += 5;
            }
        }
        return penalty;
    }

    private QaCap qaCap(int confidence, List<AgentSummary> agents, IntradayDecision decision) {
        String signal = qaSignal(agents, decision.qaStatus());
        if ("Rejected".equals(signal)) {
            return new QaCap(Math.min(confidence, 44), "Rejected QA cap applied at 44.");
        }
        if ("Needs Watch".equals(signal)) {
            return new QaCap(Math.min(confidence, 74), "Needs Watch QA cap applied at 74.");
        }
        return new QaCap(confidence, "No QA cap applied.");
    }

    private String qaSignal(List<AgentSummary> agents, String fallback) {
        return agents.stream()
                .filter(agent -> "QA / Validation Agent".equals(agent.agentName()))
                .map(AgentSummary::signal)
                .map(this::normalizeQaSignal)
                .findFirst()
                .orElse(normalizeQaSignal(fallback));
    }

    private String normalizeQaSignal(String signal) {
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

    private String band(int confidence, String qaSignal) {
        if ("Rejected".equals(qaSignal) || confidence < 45) {
            return "Avoid";
        }
        if (confidence >= 85) {
            return "Very High";
        }
        if (confidence >= 75) {
            return "High";
        }
        if (confidence >= 60) {
            return "Medium";
        }
        return "Low";
    }

    private String summary(
            int confidence,
            String band,
            int weightedConfidence,
            int blendedConfidence,
            int qaAdjustment,
            int missingDataPenalty,
            int weakSignalPenalty,
            QaCap qaCap
    ) {
        return "Final confidence is " + confidence + "/100 (" + band + "). Weighted agent score was "
                + weightedConfidence + "/100, blended score was " + blendedConfidence
                + "/100, QA adjustment was " + signed(qaAdjustment)
                + ", missing-data penalty was -" + missingDataPenalty
                + ", weak-signal penalty was -" + weakSignalPenalty
                + ". " + qaCap.reason();
    }

    private List<String> evidence(
            Map<String, Integer> contributions,
            List<WeightedAgent> weightedAgents,
            int confidence,
            String band,
            int weightedConfidence,
            int blendedConfidence,
            int qaAdjustment,
            int missingDataPenalty,
            int weakSignalPenalty,
            QaCap qaCap
    ) {
        ArrayList<String> evidence = new ArrayList<>();
        evidence.add("Final confidence score: " + confidence + "/100");
        evidence.add("Confidence band: " + band);
        evidence.add("Weighted agent score: " + weightedConfidence + "/100");
        evidence.add("Blended base score: " + blendedConfidence + "/100");
        evidence.add("QA adjustment: " + signed(qaAdjustment));
        evidence.add("Missing-data penalty: -" + missingDataPenalty);
        evidence.add("Weak-signal penalty: -" + weakSignalPenalty);
        evidence.add("QA cap: " + qaCap.reason());
        topDrivers(weightedAgents).forEach(driver -> evidence.add("Top driver: " + driver));
        topPenalties(weightedAgents).forEach(penalty -> evidence.add("Top penalty: " + penalty));
        contributions.forEach((agentName, contribution) -> evidence.add(agentName + " contribution: " + contribution));
        return evidence;
    }

    private List<String> warnings(List<AgentSummary> agents, int weakSignalPenalty, QaCap qaCap) {
        ArrayList<String> warnings = new ArrayList<>();
        warnings.add("Intraday Core Score uses Technical, Volume & Liquidity, Risk, Sector, Catalyst, Institutional Flow, Options, and Market Context. The official Nifty universe and Dynamic Universe Agent are selection/audit inputs, not weighted per-stock agents. Catalyst uses Google News RSS plus live market behavior; research/announcement lookup is disabled for intraday scan speed. Institutional Flow uses saved FII/DII, bulk/block evidence, and live Zerodha futures OI/build-up when available. Options uses live Zerodha mini-chain evidence when available. Empty, unavailable, or not-applicable institutional/options evidence is skipped instead of penalized. Social sentiment is disabled for the intraday MVP.");
        if (weakSignalPenalty > 0) {
            warnings.add("Weak specialist signals reduced final confidence by " + weakSignalPenalty + " point(s).");
        }
        if (!"No QA cap applied.".equals(qaCap.reason())) {
            warnings.add(qaCap.reason());
        }
        warnings.add("Confidence remains a decision-support score, not a profit guarantee.");
        return warnings;
    }

    private List<String> topDrivers(List<WeightedAgent> agents) {
        return agents.stream()
                .filter(agent -> agent.score() >= 7)
                .sorted(Comparator.comparingInt(WeightedAgent::contribution).reversed())
                .limit(3)
                .map(agent -> agent.name() + " " + agent.score() + "/10 (" + agent.signal() + ")")
                .toList();
    }

    private List<String> topPenalties(List<WeightedAgent> agents) {
        return agents.stream()
                .filter(this::isPenaltySignal)
                .sorted(Comparator.comparingInt(WeightedAgent::weight).reversed())
                .limit(3)
                .map(agent -> agent.name() + " " + agent.score() + "/10 (" + agent.signal() + ")")
                .toList();
    }

    private boolean isPenaltySignal(WeightedAgent agent) {
        String signal = agent.signal() == null ? "" : agent.signal().toLowerCase();
        return agent.score() <= 5
                || signal.contains("weak")
                || signal.contains("reject")
                || signal.contains("headwind")
                || signal.contains("conflict")
                || signal.contains("overextended")
                || signal.contains("negative")
                || signal.contains("no clear")
                || signal.contains("normal volume");
    }

    private String signed(int value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    private int clampAgentScore(int score) {
        return Math.max(0, Math.min(10, score));
    }

    public record ConfidenceResult(int score, String band, AgentSummary summary) {
    }

    private record WeightedAgent(String name, String signal, int score, int weight, int contribution, String sourceStatus) {
    }

    private record QaCap(int score, String reason) {
    }
}
