package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.candidates.Candidate;

@Component
@Order(45)
public class SectorRotationAgent implements IntradayAgent {
    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        String sector = candidate.stock().sector();
        double stockMove = percentMove(context.snapshot().currentPrice(), context.snapshot().previousClose());
        SectorMatch leader = matchSector(context.marketContext().leadingSectors(), sector);
        SectorMatch laggard = matchSector(context.marketContext().laggingSectors(), sector);
        String signal = signal(context.action(), leader.matched(), laggard.matched(), stockMove, leader.movePercent(), laggard.movePercent());
        int score = score(signal, stockMove, leader.movePercent(), laggard.movePercent());
        List<String> warnings = new ArrayList<>();
        if (!"live".equalsIgnoreCase(context.marketSourceStatus())) {
            warnings.add("Sector rotation is limited because live market breadth/sector context is not available.");
        }
        if (laggard.matched() && "BUY".equalsIgnoreCase(context.action())) {
            warnings.add("BUY setup conflicts with a lagging sector.");
        }
        if (leader.matched() && "SELL".equalsIgnoreCase(context.action())) {
            warnings.add("SELL setup conflicts with a leading sector.");
        }
        if ("BUY".equalsIgnoreCase(context.action()) && stockMove < 0 && leader.matched()) {
            warnings.add("Sector is leading, but the stock is not participating yet.");
        }
        if ("SELL".equalsIgnoreCase(context.action()) && stockMove > 0 && laggard.matched()) {
            warnings.add("Sector is weak, but the stock has not broken down yet.");
        }
        if (warnings.isEmpty()) {
            warnings.add("Sector support should confirm price, volume, and QA signals before execution.");
        }

        return new AgentSummary(
                "Sector Rotation Agent",
                signal,
                score,
                context.marketSourceStatus(),
                summary(sector, signal, stockMove, leader, laggard),
                List.of(
                        "Stock sector: " + sector,
                        "Stock move vs previous close: " + round(stockMove) + "%",
                        "Matched leading sector: " + (leader.matched() ? leader.rawText() : "-"),
                        "Matched lagging sector: " + (laggard.matched() ? laggard.rawText() : "-"),
                        "Leading sectors: " + list(context.marketContext().leadingSectors()),
                        "Lagging sectors: " + list(context.marketContext().laggingSectors()),
                        "Market bias: " + context.marketContext().marketBias(),
                        "Market breadth: " + context.marketContext().advances() + " advances, "
                                + context.marketContext().declines() + " declines, "
                                + context.marketContext().unchanged() + " unchanged"
                ),
                warnings,
                now
        );
    }

    private String signal(String action, boolean leading, boolean lagging, double stockMove, double leaderMove, double laggardMove) {
        if (leading && "BUY".equalsIgnoreCase(action) && stockMove >= 0) {
            return leaderMove >= 1.5 && stockMove >= 1.0 ? "Strong Tailwind" : "Tailwind";
        }
        if (lagging && "SELL".equalsIgnoreCase(action) && stockMove <= 0) {
            return laggardMove <= -1.5 && stockMove <= -1.0 ? "Strong Tailwind" : "Tailwind";
        }
        if ((lagging && "BUY".equalsIgnoreCase(action)) || (leading && "SELL".equalsIgnoreCase(action))) {
            return Math.abs(leading ? leaderMove : laggardMove) >= 1.5 ? "Strong Headwind" : "Headwind";
        }
        if (leading || lagging) {
            return "Sector Watch";
        }
        return "Neutral";
    }

    private int score(String signal, double stockMove, double leaderMove, double laggardMove) {
        int base = switch (signal) {
            case "Strong Tailwind" -> 9;
            case "Tailwind" -> 8;
            case "Strong Headwind" -> 3;
            case "Headwind" -> 4;
            case "Sector Watch" -> 6;
            default -> 5;
        };
        if (Math.abs(stockMove) >= 2.0 && (signal.contains("Tailwind"))) {
            base++;
        }
        if (Math.abs(leaderMove) >= 2.0 && signal.contains("Tailwind")) {
            base++;
        }
        if (Math.abs(laggardMove) >= 2.0 && signal.contains("Headwind")) {
            base--;
        }
        return Math.max(0, Math.min(10, base));
    }

    private String summary(String sector, String signal, double stockMove, SectorMatch leader, SectorMatch laggard) {
        String sectorMove = leader.matched()
                ? "leading sector move " + round(leader.movePercent()) + "%"
                : laggard.matched()
                ? "lagging sector move " + round(laggard.movePercent()) + "%"
                : "no direct leader/laggard match";
        return signal + " for " + sector + "; stock is moving " + round(stockMove)
                + "% versus previous close with " + sectorMove + ".";
    }

    private SectorMatch matchSector(List<String> sectors, String stockSector) {
        if (sectors == null || stockSector == null || stockSector.isBlank()) {
            return SectorMatch.none();
        }
        for (String item : sectors) {
            String normalized = sectorName(item);
            if (normalized.equalsIgnoreCase(stockSector.trim())) {
                return new SectorMatch(true, item, movePercent(item));
            }
        }
        return SectorMatch.none();
    }

    private String sectorName(String value) {
        if (value == null) {
            return "";
        }
        int percentIndex = value.indexOf('%');
        String text = percentIndex >= 0 ? value.substring(0, percentIndex) : value;
        return text.replaceAll("[+-]?\\d+(\\.\\d+)?", "").trim();
    }

    private double movePercent(String value) {
        if (value == null) {
            return 0;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("([+-]?\\d+(?:\\.\\d+)?)%").matcher(value);
        if (!matcher.find()) {
            return 0;
        }
        try {
            return Double.parseDouble(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private double percentMove(double currentPrice, double previousClose) {
        if (previousClose <= 0) {
            return 0;
        }
        return ((currentPrice - previousClose) / previousClose) * 100;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String list(List<String> values) {
        return values == null || values.isEmpty() ? "-" : String.join(", ", values);
    }

    private record SectorMatch(boolean matched, String rawText, double movePercent) {
        static SectorMatch none() {
            return new SectorMatch(false, "-", 0);
        }
    }
}
