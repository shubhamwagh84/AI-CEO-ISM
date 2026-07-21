package com.aiceo.ism.market;

import java.util.ArrayList;
import java.util.List;

public final class TechnicalSignalCalculator {
    private TechnicalSignalCalculator() {
    }

    public static Result evaluate(String action, IntradaySnapshot snapshot) {
        double priceMovePercent = percentMove(snapshot.currentPrice(), snapshot.previousClose());
        double distanceFromVwapPercent = percentMove(snapshot.currentPrice(), snapshot.vwap());
        double emaSpreadPercent = percentMove(snapshot.ema9(), snapshot.ema20());
        double intradayRangePercent = percentMove(snapshot.high(), snapshot.low());

        boolean bullishAligned = snapshot.currentPrice() > snapshot.vwap()
                && snapshot.ema9() > snapshot.ema20()
                && snapshot.currentPrice() >= snapshot.ema9()
                && snapshot.rsi() >= 50 && snapshot.rsi() <= 70;
        boolean bearishAligned = snapshot.currentPrice() < snapshot.vwap()
                && snapshot.ema9() < snapshot.ema20()
                && snapshot.currentPrice() <= snapshot.ema9()
                && snapshot.rsi() <= 45 && snapshot.rsi() >= 25;
        boolean overextendedBuy = snapshot.rsi() > 72 || distanceFromVwapPercent > 4.0;
        boolean overextendedSell = snapshot.rsi() < 25 || distanceFromVwapPercent < -4.0;

        String orbStatus = orbStatus(snapshot);
        List<String> orbNotes = orbNotes(snapshot, orbStatus);

        String signal;
        if ("BUY".equalsIgnoreCase(action) && bullishAligned && priceMovePercent >= 0 && !overextendedBuy) {
            boolean orbConfirms = "Bullish Breakout".equals(orbStatus);
            signal = (emaSpreadPercent >= 0.25 || orbConfirms) ? "Strong BUY Setup" : "BUY Setup";
        } else if ("SELL".equalsIgnoreCase(action) && bearishAligned && priceMovePercent <= 0 && !overextendedSell) {
            boolean orbConfirms = "Bearish Breakdown".equals(orbStatus);
            signal = (emaSpreadPercent <= -0.25 || orbConfirms) ? "Strong SELL Setup" : "SELL Setup";
        } else if (overextendedBuy || overextendedSell) {
            signal = "Overextended";
        } else if ((snapshot.currentPrice() > snapshot.vwap() && snapshot.ema9() > snapshot.ema20())
                || (snapshot.currentPrice() < snapshot.vwap() && snapshot.ema9() < snapshot.ema20())) {
            signal = "Watch Setup";
        } else {
            signal = "Mixed Technicals";
        }

        int score = score(signal, priceMovePercent, intradayRangePercent, distanceFromVwapPercent, emaSpreadPercent, snapshot, orbStatus);
        return new Result(signal, score, bullishAligned, bearishAligned, orbStatus, orbNotes,
                priceMovePercent, distanceFromVwapPercent, emaSpreadPercent, intradayRangePercent);
    }

    static String orbStatus(IntradaySnapshot snapshot) {
        if (snapshot.openingRangeHigh() <= 0 || snapshot.openingRangeLow() <= 0) {
            return "Not Formed";
        }
        if (snapshot.currentPrice() > snapshot.openingRangeHigh() && snapshot.relativeVolume() >= 1.2) {
            return "Bullish Breakout";
        }
        if (snapshot.currentPrice() < snapshot.openingRangeLow() && snapshot.relativeVolume() >= 1.2) {
            return "Bearish Breakdown";
        }
        return "Inside Range";
    }

    static List<String> orbNotes(IntradaySnapshot snapshot, String orbStatus) {
        List<String> notes = new ArrayList<>();
        switch (orbStatus) {
            case "Not Formed" -> notes.add("Opening range (09:15-09:30) has not fully formed yet; ORB signal unavailable.");
            case "Bullish Breakout" -> notes.add("Price is trading above the opening range high (Rs "
                    + snapshot.openingRangeHigh() + ") with volume confirmation: bullish ORB breakout.");
            case "Bearish Breakdown" -> notes.add("Price is trading below the opening range low (Rs "
                    + snapshot.openingRangeLow() + ") with volume confirmation: bearish ORB breakdown.");
            default -> notes.add("Price is inside the opening range (Rs " + snapshot.openingRangeLow()
                    + " - Rs " + snapshot.openingRangeHigh() + "); no ORB breakout yet.");
        }
        return notes;
    }

    private static int score(
            String signal,
            double priceMovePercent,
            double intradayRangePercent,
            double distanceFromVwapPercent,
            double emaSpreadPercent,
            IntradaySnapshot snapshot,
            String orbStatus
    ) {
        int score = switch (signal) {
            case "Strong BUY Setup", "Strong SELL Setup" -> 9;
            case "BUY Setup", "SELL Setup" -> 8;
            case "Watch Setup" -> 6;
            case "Overextended" -> 4;
            default -> 5;
        };
        if (Math.abs(priceMovePercent) >= 1.0 && signal.contains("Setup")) {
            score++;
        }
        if (Math.abs(emaSpreadPercent) >= 0.4 && signal.contains("Setup")) {
            score++;
        }
        if ("Bullish Breakout".equals(orbStatus) || "Bearish Breakdown".equals(orbStatus)) {
            score++;
        }
        if (intradayRangePercent > 4.5) {
            score--;
        }
        if (Math.abs(distanceFromVwapPercent) > 3.5) {
            score--;
        }
        if (snapshot.rsi() > 75 || snapshot.rsi() < 22) {
            score--;
        }
        return Math.max(1, Math.min(10, score));
    }

    private static double percentMove(double current, double base) {
        if (base == 0) {
            return 0;
        }
        return ((current - base) / base) * 100;
    }

    public record Result(
            String signal,
            int score,
            boolean bullishAligned,
            boolean bearishAligned,
            String orbStatus,
            List<String> orbNotes,
            double priceMovePercent,
            double distanceFromVwapPercent,
            double emaSpreadPercent,
            double intradayRangePercent
    ) {
    }
}
