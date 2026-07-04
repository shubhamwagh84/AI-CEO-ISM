package com.aiceo.ism.scan;

import org.springframework.stereotype.Service;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;

@Service
public class IntradayDecisionService {
    public IntradayDecision decide(Candidate candidate, IntradaySnapshot snapshot, MarketContext marketContext) {
        int technicalScore = technicalScore(snapshot);
        int volumeScore = volumeScore(snapshot);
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

        int confidence = confidence(action, technicalScore, volumeScore, riskScore, hasCatalyst, marketContext, directionalConfidence);
        String qaStatus = qaStatus(action, confidence, riskScore);
        String riskLevel = riskLevel(riskScore);
        double entry = entry(action, snapshot.currentPrice());
        double stop = stopLoss(action, snapshot.currentPrice());
        double target1 = target1(action, snapshot.currentPrice());
        double target2 = target2(action, snapshot.currentPrice());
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
        double movePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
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
        if (buy ? snapshot.rsi() >= 50 && snapshot.rsi() <= 72 : snapshot.rsi() >= 28 && snapshot.rsi() <= 48) {
            score += 14;
        } else if (buy ? snapshot.rsi() > 72 && snapshot.rsi() <= 78 : snapshot.rsi() < 28 && snapshot.rsi() >= 22) {
            score += 5;
        }

        score += switch (volumeScore(snapshot)) {
            case 9 -> 12;
            case 8 -> 10;
            case 7 -> 8;
            default -> 0;
        };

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

    private int technicalScore(IntradaySnapshot snapshot) {
        int score = 4;
        if (snapshot.currentPrice() > snapshot.vwap()) {
            score += 2;
        }
        if (snapshot.currentPrice() < snapshot.vwap()) {
            score += 2;
        }
        if (snapshot.ema9() > snapshot.ema20()) {
            score += 2;
        }
        if (snapshot.ema9() < snapshot.ema20()) {
            score += 2;
        }
        if (snapshot.rsi() >= 50 && snapshot.rsi() <= 70) {
            score += 2;
        } else if (snapshot.rsi() < 45) {
            score += 2;
        } else if (snapshot.rsi() > 70) {
            score -= 1;
        }
        return clamp(score);
    }

    private int volumeScore(IntradaySnapshot snapshot) {
        if (snapshot.relativeVolume() >= 2.0) {
            return 9;
        }
        if (snapshot.relativeVolume() >= 1.5) {
            return 8;
        }
        if (snapshot.relativeVolume() >= 1.2) {
            return 7;
        }
        return 5;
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

    private double entry(String action, double currentPrice) {
        if (action.equals("SELL")) {
            return currentPrice * 0.994;
        }
        return currentPrice * 1.006;
    }

    private double stopLoss(String action, double currentPrice) {
        if (action.equals("SELL")) {
            return currentPrice * 1.012;
        }
        return currentPrice * 0.988;
    }

    private double target1(String action, double currentPrice) {
        if (action.equals("SELL")) {
            return currentPrice * 0.978;
        }
        return currentPrice * 1.022;
    }

    private double target2(String action, double currentPrice) {
        if (action.equals("SELL")) {
            return currentPrice * 0.962;
        }
        return currentPrice * 1.038;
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

    private int clamp(int score) {
        return Math.min(10, Math.max(0, score));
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
