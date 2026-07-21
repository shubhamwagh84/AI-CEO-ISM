package com.aiceo.ism.market;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public final class BullishProbabilityCalculator {
    private static final double VWAP_FLAT_TOLERANCE_PERCENT = 0.05;
    private static final double EMA_SPREAD_FLAT_TOLERANCE_PERCENT = 0.02;
    private static final double RSI_FLAT_TOLERANCE = 1.0;
    private static final double RELATIVE_VOLUME_FLAT_TOLERANCE_RATIO = 0.05;
    private static final int SCORE_TREND_TOLERANCE = 2;

    private BullishProbabilityCalculator() {
    }

    public static Result evaluate(IntradaySnapshot snapshot, PreviousSnapshot previous) {
        TrendResult trend = trend(snapshot);
        MomentumResult momentum = momentum(snapshot);
        StrengthResult strength = strength(snapshot);
        GapResult gap = gap(snapshot);

        int totalScore = clamp(trend.score() + momentum.score() + strength.score() + gap.score(), 0, 100);
        String band = band(totalScore);
        List<String> dynamicNotes = dynamicNotes(snapshot, previous);
        Integer previousScore = previous == null ? null : previous.bullishScore();
        String scoreTrend = scoreTrend(totalScore, previousScore);

        return new Result(
                trend.score(), trend.notes(),
                momentum.score(), momentum.notes(),
                strength.score(), strength.notes(),
                gap.score(), gap.notes(),
                totalScore, band,
                dynamicNotes,
                previousScore, scoreTrend
        );
    }

    public static PreviousSnapshot toPreviousSnapshot(IntradaySnapshot snapshot, int score, OffsetDateTime now) {
        return new PreviousSnapshot(snapshot.vwap(), snapshot.ema9(), snapshot.ema20(), snapshot.rsi(),
                snapshot.relativeVolume(), score, now);
    }

    private static TrendResult trend(IntradaySnapshot snapshot) {
        int score = 0;
        List<String> notes = new ArrayList<>();

        if (snapshot.currentPrice() > snapshot.vwap()) {
            score += 10;
            notes.add("Price is above VWAP: buyers are controlling today's average traded price.");
        } else {
            notes.add("Price is at or below VWAP: no bullish VWAP confirmation.");
        }
        if (snapshot.currentPrice() > snapshot.ema9()) {
            score += 10;
            notes.add("Price is above EMA9: short-term bullish momentum.");
        } else {
            notes.add("Price is at or below EMA9: short-term momentum is not bullish.");
        }
        if (snapshot.ema9() > snapshot.ema20()) {
            score += 10;
            notes.add("EMA9 is above EMA20: short-term trend is stronger than the medium-term trend.");
        } else {
            notes.add("EMA9 is at or below EMA20: no short-term trend edge over the medium-term trend.");
        }
        if (snapshot.currentPrice() > snapshot.open()) {
            score += 10;
            notes.add("Price is above today's open: buying interest during the session.");
        } else {
            notes.add("Price is at or below today's open: no intraday buying edge yet.");
        }

        return new TrendResult(score, notes);
    }

    private static MomentumResult momentum(IntradaySnapshot snapshot) {
        int score = 0;
        List<String> notes = new ArrayList<>();

        if (snapshot.rsi() >= 50 && snapshot.rsi() <= 80) {
            score += 15;
            notes.add("RSI " + round(snapshot.rsi()) + " is in the healthy bullish momentum band (50-80).");
        } else if (snapshot.rsi() > 80) {
            notes.add("RSI " + round(snapshot.rsi()) + " is above 80: momentum may be overbought.");
        } else {
            notes.add("RSI " + round(snapshot.rsi()) + " is below 50: momentum is weak.");
        }
        if (snapshot.relativeVolume() >= 0.6) {
            score += 10;
            notes.add("Relative volume " + round(snapshot.relativeVolume()) + "x supports a reliable move.");
        } else {
            notes.add("Relative volume " + round(snapshot.relativeVolume()) + "x is thin, so the move is less reliable.");
        }

        return new MomentumResult(score, notes);
    }

    private static StrengthResult strength(IntradaySnapshot snapshot) {
        List<String> notes = new ArrayList<>();
        double range = snapshot.high() - snapshot.low();
        if (range <= 0) {
            notes.add("Intraday range not yet established (high equals low); strength held at 0.");
            return new StrengthResult(0, notes);
        }

        double position = (snapshot.currentPrice() - snapshot.low()) / range;
        int score;
        if (position >= 0.80) {
            score = 20;
            notes.add("Price is in the top 20% of today's range (position " + round(position * 100) + "%): strong buying pressure.");
        } else if (position >= 0.60) {
            score = 10;
            notes.add("Price is in the upper-middle of today's range (position " + round(position * 100) + "%).");
        } else {
            score = 0;
            notes.add("Price is in the lower part of today's range (position " + round(position * 100) + "%): weak intraday strength.");
        }
        return new StrengthResult(score, notes);
    }

    private static GapResult gap(IntradaySnapshot snapshot) {
        List<String> notes = new ArrayList<>();
        double gapPercent = percent(snapshot.open() - snapshot.previousClose(), snapshot.previousClose());
        int score;
        if (gapPercent >= 0 && gapPercent <= 1) {
            score = 10;
            notes.add("Gap " + round(gapPercent) + "% is a small gap-up, which often continues.");
        } else if (gapPercent > 1 && gapPercent <= 2) {
            score = 5;
            notes.add("Gap " + round(gapPercent) + "% is a moderate gap-up.");
        } else if (gapPercent > 2 && gapPercent <= 3) {
            score = 2;
            notes.add("Gap " + round(gapPercent) + "% is a larger gap-up with rising profit-booking risk.");
        } else if (gapPercent > 3) {
            score = -5;
            notes.add("Gap " + round(gapPercent) + "% is a large gap-up with a higher chance of profit booking.");
        } else {
            score = 0;
            notes.add("Gap " + round(gapPercent) + "% is a gap-down: no bullish gap credit.");
        }
        return new GapResult(score, notes);
    }

    private static List<String> dynamicNotes(IntradaySnapshot snapshot, PreviousSnapshot previous) {
        List<String> notes = new ArrayList<>();
        if (previous == null) {
            notes.add("First check for this position - no prior snapshot to compare yet.");
        } else {
            notes.add(vwapTrendNote(snapshot, previous));
            notes.add(emaSpreadTrendNote(snapshot, previous));
            notes.add(rsiTrendNote(snapshot, previous));
            notes.add(relativeVolumeTrendNote(snapshot, previous));
        }
        String orbStatus = TechnicalSignalCalculator.orbStatus(snapshot);
        notes.addAll(TechnicalSignalCalculator.orbNotes(snapshot, orbStatus));
        return notes;
    }

    private static String vwapTrendNote(IntradaySnapshot snapshot, PreviousSnapshot previous) {
        double changePercent = percent(snapshot.vwap() - previous.vwap(), previous.vwap());
        if (changePercent > VWAP_FLAT_TOLERANCE_PERCENT) {
            return "VWAP is rising (Rs " + round(previous.vwap()) + " -> Rs " + round(snapshot.vwap()) + " since last check).";
        }
        if (changePercent < -VWAP_FLAT_TOLERANCE_PERCENT) {
            return "VWAP is falling (Rs " + round(previous.vwap()) + " -> Rs " + round(snapshot.vwap()) + " since last check).";
        }
        return "VWAP is flat since last check.";
    }

    private static String emaSpreadTrendNote(IntradaySnapshot snapshot, PreviousSnapshot previous) {
        double spreadNow = Math.abs(percent(snapshot.ema9() - snapshot.ema20(), snapshot.ema20()));
        double spreadPrev = Math.abs(percent(previous.ema9() - previous.ema20(), previous.ema20()));
        if (spreadNow > spreadPrev + EMA_SPREAD_FLAT_TOLERANCE_PERCENT) {
            return "EMA9/EMA20 spread is widening (" + round(spreadPrev) + "% -> " + round(spreadNow) + "%): trend is accelerating.";
        }
        if (spreadNow < spreadPrev - EMA_SPREAD_FLAT_TOLERANCE_PERCENT) {
            return "EMA9/EMA20 spread is converging (" + round(spreadPrev) + "% -> " + round(spreadNow) + "%): trend is losing steam.";
        }
        return "EMA9/EMA20 spread is unchanged since last check.";
    }

    private static String rsiTrendNote(IntradaySnapshot snapshot, PreviousSnapshot previous) {
        double delta = snapshot.rsi() - previous.rsi();
        if (delta > RSI_FLAT_TOLERANCE) {
            return "RSI is rising (" + round(previous.rsi()) + " -> " + round(snapshot.rsi()) + ").";
        }
        if (delta < -RSI_FLAT_TOLERANCE) {
            return "RSI is falling (" + round(previous.rsi()) + " -> " + round(snapshot.rsi()) + ").";
        }
        return "RSI is flat since last check.";
    }

    private static String relativeVolumeTrendNote(IntradaySnapshot snapshot, PreviousSnapshot previous) {
        if (previous.relativeVolume() <= 0) {
            return "Relative volume is steady since last check.";
        }
        double ratio = snapshot.relativeVolume() / previous.relativeVolume();
        if (ratio > 1 + RELATIVE_VOLUME_FLAT_TOLERANCE_RATIO) {
            return "Relative volume is increasing (" + round(previous.relativeVolume()) + "x -> " + round(snapshot.relativeVolume()) + "x), confirming the move.";
        }
        if (ratio < 1 - RELATIVE_VOLUME_FLAT_TOLERANCE_RATIO) {
            return "Relative volume is decreasing (" + round(previous.relativeVolume()) + "x -> " + round(snapshot.relativeVolume()) + "x), so the move lacks fresh participation.";
        }
        return "Relative volume is steady since last check.";
    }

    private static String scoreTrend(int totalScore, Integer previousScore) {
        if (previousScore == null) {
            return "First check";
        }
        if (totalScore > previousScore + SCORE_TREND_TOLERANCE) {
            return "Improving";
        }
        if (totalScore < previousScore - SCORE_TREND_TOLERANCE) {
            return "Declining";
        }
        return "Stable";
    }

    private static String band(int totalScore) {
        if (totalScore >= 90) {
            return "Very Strong Bullish Setup";
        }
        if (totalScore >= 80) {
            return "Strong Bullish Setup";
        }
        if (totalScore >= 70) {
            return "Moderate Bullish Setup";
        }
        if (totalScore >= 50) {
            return "Neutral";
        }
        return "Weak Bullish Setup / Avoid Long";
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double percent(double numerator, double denominator) {
        if (denominator == 0) {
            return 0;
        }
        return numerator / denominator * 100;
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record TrendResult(int score, List<String> notes) {
    }

    private record MomentumResult(int score, List<String> notes) {
    }

    private record StrengthResult(int score, List<String> notes) {
    }

    private record GapResult(int score, List<String> notes) {
    }

    public record Result(
            int trendScore, List<String> trendNotes,
            int momentumScore, List<String> momentumNotes,
            int strengthScore, List<String> strengthNotes,
            int gapScore, List<String> gapNotes,
            int totalScore, String band,
            List<String> dynamicNotes,
            Integer previousScore, String scoreTrend
    ) {
    }

    public record PreviousSnapshot(
            double vwap, double ema9, double ema20, double rsi, double relativeVolume,
            int bullishScore, OffsetDateTime capturedAt
    ) {
    }
}
