package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;

@Component
@Order(35)
public class RiskManagementAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        double intradayRangePercent = ((snapshot.high() - snapshot.low()) / snapshot.currentPrice()) * 100;
        return new AgentSummary(
                "Risk Management Agent",
                context.riskScore() >= 7 ? "Acceptable" : "Caution",
                context.riskScore(),
                context.snapshotSourceStatus(),
                "Intraday range is " + round(intradayRangePercent) + "%; stop-loss and targets aim for risk-reward near 1:2.",
                List.of(
                        "Intraday high: Rs " + snapshot.high(),
                        "Intraday low: Rs " + snapshot.low(),
                        "Intraday range: " + round(intradayRangePercent) + "%",
                        "Risk score: " + context.riskScore() + "/10"
                ),
                intradayRangePercent > 3.5
                        ? List.of("Wide intraday range; use smaller position size and strict stop-loss.")
                        : List.of("Risk levels are derived from current OHLC data."),
                now
        );
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
