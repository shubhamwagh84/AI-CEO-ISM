package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.agents.IntradayAgentContext;
import com.aiceo.ism.agents.IntradayAgentEngine;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.stocks.Stock;

@Service
public class IntradayOpportunityBuilder {
    private final IntradayAgentEngine intradayAgentEngine;
    private final MarketDataProvider marketDataProvider;
    private final IntradayDecisionService decisionService;
    private final ConfidenceEngineService confidenceEngineService;

    public IntradayOpportunityBuilder(
            IntradayAgentEngine intradayAgentEngine,
            MarketDataProvider marketDataProvider,
            IntradayDecisionService decisionService,
            ConfidenceEngineService confidenceEngineService
    ) {
        this.intradayAgentEngine = intradayAgentEngine;
        this.marketDataProvider = marketDataProvider;
        this.decisionService = decisionService;
        this.confidenceEngineService = confidenceEngineService;
    }

    public StockOpportunity build(Candidate candidate, int index, MarketContext marketContext, OffsetDateTime now) {
        Stock stock = candidate.stock();
        IntradaySnapshot snapshot = marketDataProvider.intradaySnapshot(stock);
        String snapshotSourceStatus = marketDataProvider.sourceStatus();
        IntradayDecision decision = decisionService.decide(candidate, snapshot, marketContext);

        IntradayAgentContext agentContext = new IntradayAgentContext(
                marketContext,
                snapshot,
                index,
                decision.action(),
                decision.technicalScore(),
                decision.volumeScore(),
                decision.riskScore(),
                decision.qaStatus(),
                marketContext.sourceStatus(),
                snapshotSourceStatus
        );
        List<AgentSummary> agents = intradayAgentEngine.analyze(candidate, agentContext, now);
        QaReconciliation qaReconciliation = reconcileQa(decision, agents);
        ConfidenceEngineService.ConfidenceResult confidence = confidenceEngineService.score(decision, agents, now);
        List<AgentSummary> finalAgents = new java.util.ArrayList<>(agents);
        finalAgents.add(confidence.summary());

        return new StockOpportunity(
                0,
                stock.symbol(),
                stock.companyName(),
                stock.sector(),
                stock.exchange(),
                qaReconciliation.action(),
                snapshot.currentPrice(),
                decision.entryPrice(),
                decision.target1(),
                decision.target2(),
                decision.stopLoss(),
                decision.riskRewardRatio(),
                decision.positionSizeSuggestion(),
                decision.riskLevel(),
                confidence.score(),
                qaReconciliation.reason() + " Confidence Engine band: " + confidence.band() + ".",
                qaReconciliation.qaStatus(),
                snapshotSourceStatus,
                candidate.sources().stream().map(Enum::name).toList(),
                candidate.reasons(),
                now,
                finalAgents
        );
    }

    private QaReconciliation reconcileQa(IntradayDecision decision, List<AgentSummary> agents) {
        AgentSummary qaAgent = agents.stream()
                .filter(agent -> "QA / Validation Agent".equalsIgnoreCase(agent.agentName()))
                .findFirst()
                .orElse(null);
        if (qaAgent == null) {
            return QaReconciliation.from(decision);
        }

        String qaSignal = normalizeQaSignal(qaAgent.signal());
        if ("Rejected".equals(qaSignal)) {
            return new QaReconciliation(
                    "AVOID",
                    Math.min(decision.confidence(), 45),
                    "Rejected",
                    decision.reason() + " QA validation rejected the setup: " + qaAgent.summary()
            );
        }

        if ("Needs Watch".equals(qaSignal)) {
            String action = decision.action().equals("BUY") || decision.action().equals("SELL")
                    ? "WATCH"
                    : decision.action();
            return new QaReconciliation(
                    action,
                    Math.min(decision.confidence(), 68),
                    "Needs Watch",
                    decision.reason() + " QA validation downgraded the setup to watch: " + qaAgent.summary()
            );
        }

        if ("Approved".equals(qaSignal)) {
            return new QaReconciliation(
                    decision.action(),
                    decision.confidence(),
                    "Approved",
                    decision.reason()
            );
        }

        return QaReconciliation.from(decision);
    }

    private String normalizeQaSignal(String signal) {
        if (signal == null) {
            return "";
        }
        String normalized = signal.trim().toLowerCase();
        if (normalized.contains("reject")) {
            return "Rejected";
        }
        if (normalized.contains("watch") || normalized.contains("caution")) {
            return "Needs Watch";
        }
        if (normalized.contains("approve") || normalized.equals("pass")) {
            return "Approved";
        }
        return signal.trim();
    }

    private record QaReconciliation(
            String action,
            int confidence,
            String qaStatus,
            String reason
    ) {
        private static QaReconciliation from(IntradayDecision decision) {
            return new QaReconciliation(
                    decision.action(),
                    decision.confidence(),
                    decision.qaStatus(),
                    decision.reason()
            );
        }
    }
}
