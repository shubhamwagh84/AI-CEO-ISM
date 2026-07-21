package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.VolumeSignalCalculator;

@Component
@Order(30)
public class VolumeLiquidityAgent implements IntradayAgent {
    private static final long ACCEPTABLE_VOLUME = 150_000L;

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        double priceMovePercent = percentMove(snapshot.currentPrice(), snapshot.previousClose());
        double intradayRangePercent = percentMove(snapshot.high(), snapshot.low());
        int liquidityScore = VolumeSignalCalculator.liquidityScore(snapshot);
        int shockScore = VolumeSignalCalculator.shockScore(snapshot.relativeVolume(), Math.abs(priceMovePercent), intradayRangePercent);
        int score = VolumeSignalCalculator.combinedScore(snapshot, priceMovePercent, intradayRangePercent);
        String signal = VolumeSignalCalculator.signal(score, liquidityScore, shockScore, snapshot.relativeVolume());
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
