package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;

public class LiquidityFilterAgent implements IntradayAgent {
    private static final long EXCELLENT_VOLUME = 1_000_000L;
    private static final long GOOD_VOLUME = 500_000L;
    private static final long ACCEPTABLE_VOLUME = 150_000L;
    private static final long WEAK_VOLUME = 75_000L;

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        int score = liquidityScore(snapshot);
        String signal = signal(score);

        List<String> warnings = new ArrayList<>();
        if (score < 5) {
            warnings.add("Liquidity is weak; entry and exit may be difficult for intraday execution.");
        }
        if (snapshot.relativeVolume() < 1.0) {
            warnings.add("Current participation is below average volume.");
        }
        if (snapshot.volume() < ACCEPTABLE_VOLUME) {
            warnings.add("Current traded volume is below the preferred intraday threshold.");
        }
        if (warnings.isEmpty()) {
            warnings.add("Liquidity is acceptable, but execution should still use live bid/ask confirmation.");
        }

        return new AgentSummary(
                "Liquidity Filter Agent",
                signal,
                score,
                context.snapshotSourceStatus(),
                "Tradability is " + signal.toLowerCase() + " with " + snapshot.volume()
                        + " shares and " + round(snapshot.relativeVolume()) + "x relative volume.",
                List.of(
                        "Current volume: " + snapshot.volume(),
                        "Average volume: " + snapshot.averageVolume(),
                        "Relative volume: " + round(snapshot.relativeVolume()) + "x",
                        "Current price: Rs " + round(snapshot.currentPrice()),
                        "Liquidity verdict: " + signal
                ),
                warnings,
                now
        );
    }

    private int liquidityScore(IntradaySnapshot snapshot) {
        int score = 4;
        if (snapshot.volume() >= EXCELLENT_VOLUME) {
            score += 3;
        } else if (snapshot.volume() >= GOOD_VOLUME) {
            score += 2;
        } else if (snapshot.volume() >= ACCEPTABLE_VOLUME) {
            score += 1;
        } else if (snapshot.volume() < WEAK_VOLUME) {
            score -= 2;
        }

        if (snapshot.relativeVolume() >= 2.0) {
            score += 2;
        } else if (snapshot.relativeVolume() >= 1.2) {
            score += 1;
        } else if (snapshot.relativeVolume() < 0.7) {
            score -= 1;
        }

        if (snapshot.currentPrice() < 20) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    private String signal(int score) {
        if (score >= 9) {
            return "Excellent";
        }
        if (score >= 7) {
            return "Good";
        }
        if (score >= 5) {
            return "Acceptable";
        }
        if (score >= 3) {
            return "Weak";
        }
        return "Reject";
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
