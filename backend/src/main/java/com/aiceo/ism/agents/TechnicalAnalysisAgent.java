package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.TechnicalSignalCalculator;

@Component
@Order(20)
public class TechnicalAnalysisAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        TechnicalSignalCalculator.Result result = TechnicalSignalCalculator.evaluate(context.action(), snapshot);
        double gapPercent = percentMove(snapshot.open(), snapshot.previousClose());

        List<String> warnings = new ArrayList<>();
        if (snapshot.rsi() > 70) {
            warnings.add("RSI is above 70, so the stock may be overextended.");
        }
        if (snapshot.rsi() < 35) {
            warnings.add("RSI is below 35, so downside momentum may still be active.");
        }
        if (Math.abs(result.distanceFromVwapPercent()) > 3.0) {
            warnings.add("Price is far from VWAP; wait for a cleaner entry or retest.");
        }
        if (result.intradayRangePercent() > 4.0) {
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
        if ("Not Formed".equals(result.orbStatus()) || "Inside Range".equals(result.orbStatus())) {
            warnings.addAll(result.orbNotes());
        }

        return new AgentSummary(
                "Technical Analysis Agent",
                result.signal(),
                result.score(),
                context.snapshotSourceStatus(),
                summary(result, snapshot),
                List.of(
                        "Current price: Rs " + round(snapshot.currentPrice()),
                        "Previous close: Rs " + round(snapshot.previousClose()),
                        "Open: Rs " + round(snapshot.open()),
                        "High: Rs " + round(snapshot.high()),
                        "Low: Rs " + round(snapshot.low()),
                        "Price move vs previous close: " + round(result.priceMovePercent()) + "%",
                        "Opening gap: " + round(gapPercent) + "%",
                        "Intraday range: " + round(result.intradayRangePercent()) + "%",
                        "VWAP: Rs " + round(snapshot.vwap()),
                        "Distance from VWAP: " + round(result.distanceFromVwapPercent()) + "%",
                        "EMA 9: Rs " + round(snapshot.ema9()),
                        "EMA 20: Rs " + round(snapshot.ema20()),
                        "EMA spread: " + round(result.emaSpreadPercent()) + "%",
                        "RSI: " + round(snapshot.rsi()),
                        "Opening range high: Rs " + round(snapshot.openingRangeHigh()),
                        "Opening range low: Rs " + round(snapshot.openingRangeLow()),
                        "ORB status: " + result.orbStatus(),
                        "Technical score: " + result.score() + "/10"
                ),
                warnings,
                now
        );
    }

    private String summary(TechnicalSignalCalculator.Result result, IntradaySnapshot snapshot) {
        String vwapSide = snapshot.currentPrice() >= snapshot.vwap() ? "above VWAP" : "below VWAP";
        String emaSide = snapshot.ema9() >= snapshot.ema20() ? "EMA9 above EMA20" : "EMA9 below EMA20";
        String orbSuffix = "Bullish Breakout".equals(result.orbStatus()) || "Bearish Breakdown".equals(result.orbStatus())
                ? " " + result.orbNotes().get(0)
                : "";
        return result.signal() + ": price is " + vwapSide + ", " + emaSide + ", RSI is " + round(snapshot.rsi())
                + ", price move is " + round(result.priceMovePercent()) + "%, VWAP distance is "
                + round(result.distanceFromVwapPercent()) + "%, and EMA spread is " + round(result.emaSpreadPercent())
                + "%." + orbSuffix;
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
