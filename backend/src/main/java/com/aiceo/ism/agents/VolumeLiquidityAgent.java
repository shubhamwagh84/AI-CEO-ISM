package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;

@Component
@Order(30)
public class VolumeLiquidityAgent implements IntradayAgent {
    private static final long EXCELLENT_VOLUME = 1_000_000L;
    private static final long GOOD_VOLUME = 500_000L;
    private static final long ACCEPTABLE_VOLUME = 150_000L;
    private static final long WEAK_VOLUME = 75_000L;

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        double priceMovePercent = percentMove(snapshot.currentPrice(), snapshot.previousClose());
        double intradayRangePercent = percentMove(snapshot.high(), snapshot.low());
        int liquidityScore = liquidityScore(snapshot);
        int shockScore = shockScore(snapshot.relativeVolume(), Math.abs(priceMovePercent), intradayRangePercent);
        int score = combinedScore(liquidityScore, shockScore, snapshot.relativeVolume());
        String signal = signal(score, liquidityScore, shockScore, snapshot.relativeVolume());
        List<String> warnings = warnings(snapshot, liquidityScore, shockScore, priceMovePercent, intradayRangePercent);

        return new AgentSummary(
                "Volume & Liquidity Agent",
                signal,
                score,
                context.snapshotSourceStatus(),
                summary(signal, snapshot, liquidityScore, shockScore),
                List.of(
                        "Relative volume: " + round(snapshot.relativeVolume()) + "x",
                        "Current volume: " + snapshot.volume(),
                        "Average volume: " + snapshot.averageVolume(),
                        "Price move vs previous close: " + round(priceMovePercent) + "%",
                        "Intraday range: " + round(intradayRangePercent) + "%",
                        "Liquidity sub-score: " + liquidityScore + "/10",
                        "Volume shock sub-score: " + shockScore + "/10",
                        "Tradability verdict: " + tradability(liquidityScore)
                ),
                warnings,
                now
        );
    }

    private int combinedScore(int liquidityScore, int shockScore, double relativeVolume) {
        int score = Math.round((liquidityScore * 0.6f) + (shockScore * 0.4f));
        if (liquidityScore <= 3) {
            score = Math.min(score, 4);
        }
        if (relativeVolume < 0.7) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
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

    private int shockScore(double relativeVolume, double absolutePriceMovePercent, double intradayRangePercent) {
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

    private String signal(int score, int liquidityScore, int shockScore, double relativeVolume) {
        if (liquidityScore <= 2 || score <= 3) {
            return "Reject";
        }
        if (liquidityScore <= 4) {
            return "Weak Liquidity";
        }
        if (score >= 9 && shockScore >= 8 && relativeVolume >= 2.0) {
            return "High Participation";
        }
        if (score >= 7) {
            return "Tradable Volume";
        }
        if (shockScore <= 5) {
            return "Normal Volume";
        }
        return "Acceptable Liquidity";
    }

    private String tradability(int liquidityScore) {
        if (liquidityScore >= 7) {
            return "Pass";
        }
        if (liquidityScore >= 5) {
            return "Caution";
        }
        return "Reject";
    }

    private String summary(String signal, IntradaySnapshot snapshot, int liquidityScore, int shockScore) {
        return signal + ": relative volume is " + round(snapshot.relativeVolume())
                + "x, current volume is " + snapshot.volume()
                + ", liquidity sub-score is " + liquidityScore
                + "/10, and volume shock sub-score is " + shockScore + "/10.";
    }

    private List<String> warnings(
            IntradaySnapshot snapshot,
            int liquidityScore,
            int shockScore,
            double priceMovePercent,
            double intradayRangePercent
    ) {
        List<String> warnings = new ArrayList<>();
        if (liquidityScore <= 4) {
            warnings.add("Liquidity is weak; entry and exit may be difficult for intraday execution.");
        }
        if (shockScore <= 5) {
            warnings.add("No strong volume shock is visible yet.");
        }
        if (snapshot.relativeVolume() < 1.2) {
            warnings.add("Relative volume is not strong enough for aggressive intraday sizing.");
        }
        if (snapshot.volume() < ACCEPTABLE_VOLUME) {
            warnings.add("Current traded volume is below the preferred intraday threshold.");
        }
        if (Math.abs(priceMovePercent) > 4.0) {
            warnings.add("Price has already moved sharply; avoid chasing without a fresh setup.");
        }
        if (intradayRangePercent > 4.0) {
            warnings.add("Wide intraday range can increase slippage and stop-loss risk.");
        }
        if (warnings.isEmpty()) {
            warnings.add("Volume and liquidity are acceptable; confirm live bid/ask quality before execution.");
        }
        return warnings;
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
