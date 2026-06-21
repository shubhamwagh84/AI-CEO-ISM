package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;

@Component
@Order(30)
public class VolumeLiquidityAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        return new AgentSummary(
                "Volume and Liquidity Agent",
                snapshot.relativeVolume() >= 1.5 ? "Strong" : "Normal",
                context.volumeScore(),
                context.snapshotSourceStatus(),
                "Volume is " + snapshot.relativeVolume() + "x average with " + snapshot.volume() + " shares in the current analysis window.",
                List.of(
                        "Relative volume: " + snapshot.relativeVolume() + "x",
                        "Current volume: " + snapshot.volume(),
                        "Average volume: " + snapshot.averageVolume(),
                        "Liquidity score: " + context.volumeScore() + "/10"
                ),
                snapshot.relativeVolume() < 1.2
                        ? List.of("Relative volume is not strong enough for aggressive intraday sizing.")
                        : List.of("Confirm volume expansion remains active before execution."),
                now
        );
    }
}
