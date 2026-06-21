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
        String vwapSignal = snapshot.currentPrice() > snapshot.vwap() ? "above VWAP" : "below VWAP";
        String emaSignal = snapshot.ema9() > snapshot.ema20() ? "EMA 9 above EMA 20" : "EMA 9 below EMA 20";
        List<String> warnings = new ArrayList<>();
        if (snapshot.rsi() > 70) {
            warnings.add("RSI is above 70, so the stock may be overextended.");
        }
        if (snapshot.rsi() < 35) {
            warnings.add("RSI is below 35, so downside momentum may still be active.");
        }
        if (!context.qaStatus().equalsIgnoreCase("Approved")) {
            warnings.add("QA status is " + context.qaStatus() + "; confirm setup before trading.");
        }
        return new AgentSummary(
                "Technical Analysis Agent",
                context.action(),
                context.technicalScore(),
                context.snapshotSourceStatus(),
                "Price is " + vwapSignal + ", " + emaSignal + ", RSI is " + snapshot.rsi() + ".",
                List.of(
                        "Current price: Rs " + snapshot.currentPrice(),
                        "VWAP: Rs " + snapshot.vwap(),
                        "EMA 9: Rs " + snapshot.ema9(),
                        "EMA 20: Rs " + snapshot.ema20(),
                        "RSI: " + snapshot.rsi()
                ),
                warnings,
                now
        );
    }
}
