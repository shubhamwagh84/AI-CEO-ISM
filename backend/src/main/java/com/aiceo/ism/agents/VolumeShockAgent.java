package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;

public class VolumeShockAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        double priceMovePercent = percentMove(snapshot.currentPrice(), snapshot.previousClose());
        double intradayRangePercent = percentMove(snapshot.high(), snapshot.low());
        int score = score(snapshot.relativeVolume(), Math.abs(priceMovePercent), intradayRangePercent);
        String signal = signal(score, snapshot.relativeVolume());

        List<String> warnings = new ArrayList<>();
        if (snapshot.relativeVolume() < 1.2) {
            warnings.add("No strong volume shock is visible yet.");
        }
        if (Math.abs(priceMovePercent) > 4.0) {
            warnings.add("Price has already moved sharply; avoid chasing without a fresh setup.");
        }
        if (intradayRangePercent > 4.0) {
            warnings.add("Wide intraday range can increase slippage and stop-loss risk.");
        }
        if (warnings.isEmpty()) {
            warnings.add("Volume shock is useful only if price action and QA confirmation stay aligned.");
        }

        return new AgentSummary(
                "Volume Shock Agent",
                signal,
                score,
                context.snapshotSourceStatus(),
                signal + " detected: relative volume is " + round(snapshot.relativeVolume())
                        + "x with price move of " + round(priceMovePercent) + "%.",
                List.of(
                        "Relative volume: " + round(snapshot.relativeVolume()) + "x",
                        "Price move vs previous close: " + round(priceMovePercent) + "%",
                        "Intraday range: " + round(intradayRangePercent) + "%",
                        "Current volume: " + snapshot.volume(),
                        "Previous close: Rs " + round(snapshot.previousClose())
                ),
                warnings,
                now
        );
    }

    private int score(double relativeVolume, double absolutePriceMovePercent, double intradayRangePercent) {
        int score = 4;
        if (relativeVolume >= 3.0) {
            score += 4;
        } else if (relativeVolume >= 2.0) {
            score += 3;
        } else if (relativeVolume >= 1.5) {
            score += 2;
        } else if (relativeVolume >= 1.2) {
            score += 1;
        }

        if (absolutePriceMovePercent >= 2.0) {
            score += 1;
        }
        if (intradayRangePercent >= 2.5) {
            score += 1;
        }
        if (intradayRangePercent > 5.0) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    private String signal(int score, double relativeVolume) {
        if (score >= 9 && relativeVolume >= 2.5) {
            return "Strong Volume Shock";
        }
        if (score >= 8) {
            return "Volume Expansion";
        }
        if (score >= 6) {
            return "Building Volume";
        }
        return "Normal Volume";
    }

    private double percentMove(double current, double base) {
        if (base == 0) {
            return 0;
        }
        return ((current - base) / base) * 100;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
