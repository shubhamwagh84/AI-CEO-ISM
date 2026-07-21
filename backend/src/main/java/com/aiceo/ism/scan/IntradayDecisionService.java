package com.aiceo.ism.scan;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.TechnicalSignalCalculator;
import com.aiceo.ism.market.VolumeSignalCalculator;

@Service
public class IntradayDecisionService {
    private final double stopAtrMultiplier;
    private final double entryBufferRatio;
    private final double target1StopMultiplier;
    private final double target2RewardMultiplier;
    private final double minStopPercent;
    private final double maxStopPercent;

    public IntradayDecisionService(
            @Value("${app.intraday.stop-atr-multiplier:1.0}") double stopAtrMultiplier,
            @Value("${app.intraday.entry-buffer-ratio:0.25}") double entryBufferRatio,
            @Value("${app.intraday.target1-stop-multiplier:3.0}") double target1StopMultiplier,
            @Value("${app.intraday.target2-reward-multiplier:2.0}") double target2RewardMultiplier,
            @Value("${app.intraday.min-stop-percent:0.4}") double minStopPercent,
            @Value("${app.intraday.max-stop-percent:3.0}") double maxStopPercent
    ) {
        this.stopAtrMultiplier = stopAtrMultiplier;
        this.entryBufferRatio = entryBufferRatio;
        this.target1StopMultiplier = target1StopMultiplier;
        this.target2RewardMultiplier = target2RewardMultiplier;
        this.minStopPercent = Math.max(0.05, minStopPercent);
        this.maxStopPercent = Math.max(this.minStopPercent, maxStopPercent);
    }

    public IntradayDecision decide(Candidate candidate, IntradaySnapshot snapshot, MarketContext marketContext) {
        int riskScore = riskScore(snapshot);
        DirectionScore buyScore = directionScore("BUY", snapshot, marketContext, candidate);
        DirectionScore sellScore = directionScore("SELL", snapshot, marketContext, candidate);
        boolean strongVolume = snapshot.relativeVolume() >= 1.2;
        boolean hasCatalyst = candidate.sources().contains(CandidateSource.NEWS_CATALYST)
                || candidate.sources().contains(CandidateSource.RESEARCH_ANNOUNCEMENT);
        boolean highRisk = riskScore <= 5;

        String action;
        int directionalConfidence;
        if (buyScore.score() >= 70 && buyScore.score() >= sellScore.score() && !highRisk) {
            action = "BUY";
            directionalConfidence = buyScore.score();
        } else if (sellScore.score() >= 70 && sellScore.score() > buyScore.score() && !highRisk) {
            action = "SELL";
            directionalConfidence = sellScore.score();
        } else if (Math.max(buyScore.score(), sellScore.score()) >= 58
                || hasCatalyst
                || strongVolume
                || candidate.sources().contains(CandidateSource.SECTOR_MOMENTUM)) {
            action = "WATCH";
            directionalConfidence = Math.max(buyScore.score(), sellScore.score());
        } else {
            action = "AVOID";
            directionalConfidence = Math.max(buyScore.score(), sellScore.score());
        }

        // Computed AFTER the action is finalized, from the same shared calculators the
        // specialist agents use for the identical (action, snapshot) pair, so the score that
        // gated the action and the score the Confidence Engine weights can no longer disagree.
        int technicalScore = TechnicalSignalCalculator.evaluate(action, snapshot).score();
        int volumeScore = VolumeSignalCalculator.combinedScore(snapshot, movePercent(snapshot), rangePercent(snapshot));

        int confidence = confidence(action, technicalScore, volumeScore, riskScore, hasCatalyst, marketContext, directionalConfidence);
        String qaStatus = qaStatus(action, confidence, riskScore);
        String riskLevel = riskLevel(riskScore);
        double stopDistancePercent = stopDistancePercent(snapshot);
        double entry = entry(action, snapshot.currentPrice(), stopDistancePercent);
        double stop = stopLoss(action, snapshot.currentPrice(), stopDistancePercent);
        double target1 = target1(action, snapshot.currentPrice(), stopDistancePercent);
        double target2 = target2(entry, target1);
        double riskRewardRatio = riskRewardRatio(action, entry, target1, stop);

        return new IntradayDecision(
                action,
                confidence,
                riskLevel,
                qaStatus,
                reason(action, strongVolume, hasCatalyst),
                round(entry),
                round(target1),
                round(target2),
                round(stop),
                riskRewardRatio,
                positionSizeSuggestion(riskLevel),
                technicalScore,
                volumeScore,
                riskScore
        );
    }

    private DirectionScore directionScore(String side, IntradaySnapshot snapshot, MarketContext marketContext, Candidate candidate) {
        int score = 0;
        double movePercent = movePercent(snapshot);
        boolean buy = "BUY".equals(side);

        if (buy ? snapshot.currentPrice() > snapshot.vwap() : snapshot.currentPrice() < snapshot.vwap()) {
            score += 22;
        }
        if (buy ? snapshot.ema9() > snapshot.ema20() : snapshot.ema9() < snapshot.ema20()) {
            score += 22;
        }
        if (buy ? snapshot.currentPrice() >= snapshot.ema9() : snapshot.currentPrice() <= snapshot.ema9()) {
            score += 10;
        }
        if (buy ? movePercent >= 0 : movePercent <= 0) {
            score += 8;
        }
        // RSI bands below are the same canonical thresholds TechnicalSignalCalculator uses for
        // bullishAligned/bearishAligned (50-70 / 25-45) and its overextended cutoff (72 / 22), so
        // this directional gate can no longer disagree with the Technical Analysis Agent's signal
        // for the same snapshot (e.g. RSI=71 used to pass here at the old 50-72 band while the
        // agent's own 50-70 band already called it "Watch Setup" for the identical data).
        if (buy ? snapshot.rsi() >= 50 && snapshot.rsi() <= 70 : snapshot.rsi() >= 25 && snapshot.rsi() <= 45) {
            score += 14;
        } else if (buy ? snapshot.rsi() > 70 && snapshot.rsi() <= 72 : snapshot.rsi() < 25 && snapshot.rsi() >= 22) {
            score += 5;
        }

        score += volumeBonus(VolumeSignalCalculator.combinedScore(snapshot, movePercent, rangePercent(snapshot)));

        score += switch (riskScore(snapshot)) {
            case 8 -> 7;
            case 6 -> 4;
            default -> 0;
        };

        boolean hasCatalyst = candidate.sources().contains(CandidateSource.NEWS_CATALYST)
                || candidate.sources().contains(CandidateSource.RESEARCH_ANNOUNCEMENT);
        if (hasCatalyst) {
            score += 3;
        }
        if ((buy && marketContext.preferredSide().equalsIgnoreCase("Buy"))
                || (!buy && marketContext.preferredSide().equalsIgnoreCase("Sell"))) {
            score += 5;
        }

        return new DirectionScore(side, Math.min(100, Math.max(0, score)));
    }

    private int volumeBonus(int volumeScore) {
        if (volumeScore >= 9) {
            return 12;
        }
        if (volumeScore >= 8) {
            return 10;
        }
        if (volumeScore >= 7) {
            return 8;
        }
        return 0;
    }

    private double movePercent(IntradaySnapshot snapshot) {
        return percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
    }

    private double rangePercent(IntradaySnapshot snapshot) {
        return percent(snapshot.high() - snapshot.low(), snapshot.currentPrice());
    }

    private int riskScore(IntradaySnapshot snapshot) {
        double rangePercent = (snapshot.high() - snapshot.low()) / snapshot.currentPrice() * 100;
        if (rangePercent > 5) {
            return 4;
        }
        if (rangePercent > 3.5) {
            return 6;
        }
        return 8;
    }

    private int confidence(String action, int technicalScore, int volumeScore, int riskScore, boolean hasCatalyst, MarketContext marketContext, int directionalConfidence) {
        if (action.equals("AVOID")) {
            return 42;
        }
        int confidence = (technicalScore * 4) + (volumeScore * 3) + (riskScore * 2);
        if (hasCatalyst) {
            confidence += 6;
        }
        if (marketContext.preferredSide().equalsIgnoreCase("Buy") && action.equals("BUY")) {
            confidence += 5;
        }
        if (marketContext.preferredSide().equalsIgnoreCase("Sell") && action.equals("SELL")) {
            confidence += 5;
        }
        if (action.equals("WATCH")) {
            confidence -= 8;
        }
        confidence = Math.round((confidence * 0.6f) + (directionalConfidence * 0.4f));
        return Math.min(92, Math.max(45, confidence));
    }

    private String qaStatus(String action, int confidence, int riskScore) {
        if (action.equals("AVOID") || riskScore <= 5) {
            return "Rejected";
        }
        if (action.equals("WATCH") || confidence < 70) {
            return "Needs Watch";
        }
        return "Approved";
    }

    private String riskLevel(int riskScore) {
        if (riskScore >= 8) {
            return "Low";
        }
        if (riskScore >= 6) {
            return "Medium";
        }
        return "High";
    }

    private String positionSizeSuggestion(String riskLevel) {
        return switch (riskLevel) {
            case "Low" -> "Normal size, keep per-trade loss within plan";
            case "Medium" -> "Half to normal size, wait for confirmation";
            default -> "Avoid or use very small size only";
        };
    }

    private double stopDistancePercent(IntradaySnapshot snapshot) {
        double atrPercent = snapshot.currentPrice() > 0
                ? (snapshot.atr() / snapshot.currentPrice()) * 100
                : minStopPercent;
        return clampPercent(atrPercent * stopAtrMultiplier, minStopPercent, maxStopPercent);
    }

    private double entry(String action, double currentPrice, double stopDistancePercent) {
        double bufferPercent = stopDistancePercent * entryBufferRatio;
        if (action.equals("SELL")) {
            return currentPrice * (1 - bufferPercent / 100);
        }
        return currentPrice * (1 + bufferPercent / 100);
    }

    private double stopLoss(String action, double currentPrice, double stopDistancePercent) {
        if (action.equals("SELL")) {
            return currentPrice * (1 + stopDistancePercent / 100);
        }
        return currentPrice * (1 - stopDistancePercent / 100);
    }

    private double target1(String action, double currentPrice, double stopDistancePercent) {
        double target1DistancePercent = stopDistancePercent * target1StopMultiplier;
        if (action.equals("SELL")) {
            return currentPrice * (1 - target1DistancePercent / 100);
        }
        return currentPrice * (1 + target1DistancePercent / 100);
    }

    private double target2(double entry, double target1) {
        return entry + target2RewardMultiplier * (target1 - entry);
    }

    private double clampPercent(double value, double min, double max) {
        return Math.min(max, Math.max(min, value));
    }

    private String reason(String action, boolean strongVolume, boolean hasCatalyst) {
        if (action.equals("BUY")) {
            return "Potential upside setup with bullish technical confirmation, healthy volume, and acceptable risk.";
        }
        if (action.equals("SELL")) {
            return "Potential downside setup with bearish technical confirmation, healthy volume, and controlled risk.";
        }
        if (action.equals("WATCH") && hasCatalyst) {
            return "Catalyst is present, but full technical confirmation is pending.";
        }
        if (action.equals("WATCH") && strongVolume) {
            return "Activity is building, but signal quality needs confirmation.";
        }
        if (action.equals("WATCH")) {
            return "Signals are mixed and do not justify a confirmed intraday action.";
        }
        return "Risk or confirmation quality is not strong enough for an intraday setup.";
    }

    private double riskRewardRatio(String action, double entry, double target1, double stop) {
        double reward = action.equals("SELL") ? entry - target1 : target1 - entry;
        double risk = action.equals("SELL") ? stop - entry : entry - stop;
        if (risk <= 0) {
            return 0;
        }
        return round(reward / risk);
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private double percent(double numerator, double denominator) {
        if (denominator == 0) {
            return 0;
        }
        return numerator / denominator * 100;
    }

    private record DirectionScore(String side, int score) {
    }
}
