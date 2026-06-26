package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;

@Component
@Order(20)
public class TechnicalAnalysisAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        double priceMovePercent = percentMove(snapshot.currentPrice(), snapshot.previousClose());
        double gapPercent = percentMove(snapshot.open(), snapshot.previousClose());
        double intradayRangePercent = percentMove(snapshot.high(), snapshot.low());
        double distanceFromVwapPercent = percentMove(snapshot.currentPrice(), snapshot.vwap());
        double emaSpreadPercent = percentMove(snapshot.ema9(), snapshot.ema20());
        String signal = signal(context.action(), snapshot, priceMovePercent, distanceFromVwapPercent, emaSpreadPercent);
        int score = technicalScore(snapshot, signal, priceMovePercent, intradayRangePercent, distanceFromVwapPercent, emaSpreadPercent);
        List<String> warnings = new ArrayList<>();
        if (snapshot.rsi() > 70) {
            warnings.add("RSI is above 70, so the stock may be overextended.");
        }
        if (snapshot.rsi() < 35) {
            warnings.add("RSI is below 35, so downside momentum may still be active.");
        }
        if (Math.abs(distanceFromVwapPercent) > 3.0) {
            warnings.add("Price is far from VWAP; wait for a cleaner entry or retest.");
        }
        if (intradayRangePercent > 4.0) {
            warnings.add("Intraday range is wide, so stop-loss risk may be higher.");
        }
        if ("BUY".equalsIgnoreCase(context.action()) && snapshot.currentPrice() < snapshot.ema9()) {
            warnings.add("BUY setup price is still below EMA9, so immediate momentum is incomplete.");
        }
        if ("SELL".equalsIgnoreCase(context.action()) && snapshot.currentPrice() > snapshot.ema9()) {
            warnings.add("SELL setup price is still above EMA9, so downside momentum is incomplete.");
        }
        if (!context.qaStatus().equalsIgnoreCase("Approved")) {
            warnings.add("QA status is " + context.qaStatus() + "; confirm setup before trading.");
        }
        return new AgentSummary(
                "Technical Analysis Agent",
                signal,
                score,
                context.snapshotSourceStatus(),
                summary(signal, snapshot, priceMovePercent, distanceFromVwapPercent, emaSpreadPercent),
                List.of(
                        "Current price: Rs " + round(snapshot.currentPrice()),
                        "Previous close: Rs " + round(snapshot.previousClose()),
                        "Open: Rs " + round(snapshot.open()),
                        "High: Rs " + round(snapshot.high()),
                        "Low: Rs " + round(snapshot.low()),
                        "Price move vs previous close: " + round(priceMovePercent) + "%",
                        "Opening gap: " + round(gapPercent) + "%",
                        "Intraday range: " + round(intradayRangePercent) + "%",
                        "VWAP: Rs " + round(snapshot.vwap()),
                        "Distance from VWAP: " + round(distanceFromVwapPercent) + "%",
                        "EMA 9: Rs " + round(snapshot.ema9()),
                        "EMA 20: Rs " + round(snapshot.ema20()),
                        "EMA spread: " + round(emaSpreadPercent) + "%",
                        "RSI: " + round(snapshot.rsi()),
                        "Technical score: " + score + "/10"
                ),
                warnings,
                now
        );
    }

    private String signal(String action, IntradaySnapshot snapshot, double priceMovePercent, double distanceFromVwapPercent, double emaSpreadPercent) {
        boolean bullish = snapshot.currentPrice() > snapshot.vwap()
                && snapshot.ema9() > snapshot.ema20()
                && snapshot.currentPrice() >= snapshot.ema9()
                && snapshot.rsi() >= 50
                && snapshot.rsi() <= 70;
        boolean bearish = snapshot.currentPrice() < snapshot.vwap()
                && snapshot.ema9() < snapshot.ema20()
                && snapshot.currentPrice() <= snapshot.ema9()
                && snapshot.rsi() <= 45
                && snapshot.rsi() >= 25;
        boolean overextendedBuy = snapshot.rsi() > 72 || distanceFromVwapPercent > 4.0;
        boolean overextendedSell = snapshot.rsi() < 25 || distanceFromVwapPercent < -4.0;

        if ("BUY".equalsIgnoreCase(action) && bullish && priceMovePercent >= 0 && !overextendedBuy) {
            return emaSpreadPercent >= 0.25 ? "Strong BUY Setup" : "BUY Setup";
        }
        if ("SELL".equalsIgnoreCase(action) && bearish && priceMovePercent <= 0 && !overextendedSell) {
            return emaSpreadPercent <= -0.25 ? "Strong SELL Setup" : "SELL Setup";
        }
        if (overextendedBuy || overextendedSell) {
            return "Overextended";
        }
        if ((snapshot.currentPrice() > snapshot.vwap() && snapshot.ema9() > snapshot.ema20())
                || (snapshot.currentPrice() < snapshot.vwap() && snapshot.ema9() < snapshot.ema20())) {
            return "Watch Setup";
        }
        return "Mixed Technicals";
    }

    private int technicalScore(
            IntradaySnapshot snapshot,
            String signal,
            double priceMovePercent,
            double intradayRangePercent,
            double distanceFromVwapPercent,
            double emaSpreadPercent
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

    private String summary(String signal, IntradaySnapshot snapshot, double priceMovePercent, double distanceFromVwapPercent, double emaSpreadPercent) {
        String vwapSide = snapshot.currentPrice() >= snapshot.vwap() ? "above VWAP" : "below VWAP";
        String emaSide = snapshot.ema9() >= snapshot.ema20() ? "EMA9 above EMA20" : "EMA9 below EMA20";
        return signal + ": price is " + vwapSide + ", " + emaSide + ", RSI is " + round(snapshot.rsi())
                + ", price move is " + round(priceMovePercent) + "%, VWAP distance is "
                + round(distanceFromVwapPercent) + "%, and EMA spread is " + round(emaSpreadPercent) + "%.";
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
