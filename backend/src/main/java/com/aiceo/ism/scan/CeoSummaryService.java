package com.aiceo.ism.scan;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.market.MarketContext;

@Service
public class CeoSummaryService {
    public String summarize(ScanResult result) {
        List<StockOpportunity> opportunities = result.opportunities();
        if (opportunities.isEmpty()) {
            return "No opportunities passed the current discovery, risk, and QA checks. No trade is better than unsupported evidence.";
        }
        MarketContext market = result.marketContext();
        long approved = opportunities.stream().filter(item -> "Approved".equals(item.qaStatus())).count();
        long watch = opportunities.stream().filter(item -> "Needs Watch".equals(item.qaStatus())).count();
        long buy = opportunities.stream().filter(item -> "BUY".equalsIgnoreCase(item.action())).count();
        long sell = opportunities.stream().filter(item -> "SELL".equalsIgnoreCase(item.action())).count();
        String leaders = market == null || market.leadingSectors() == null || market.leadingSectors().isEmpty()
                ? "no confirmed sector leader" : String.join(", ", market.leadingSectors().stream().limit(3).toList());
        String top = opportunities.stream().limit(3)
                .map(item -> "%s %s (%d/100, %s, %s)".formatted(
                        item.symbol(), item.action(), item.confidence(), item.qaStatus(), confirmations(item)))
                .collect(Collectors.joining("; "));
        String marketText = market == null ? "Market context is unavailable"
                : "Market is %s with %s risk; leading sectors: %s".formatted(
                        market.marketBias(), market.riskEnvironment(), leaders);
        return "%s. Ranked %d opportunities: %d BUY, %d SELL, %d QA-approved, and %d watch. Top evidence: %s. Institutional Flow Agent uses saved FII/DII flow, bulk/block evidence, and live futures OI when available; options evidence is shown only when available. This is decision support, not financial advice."
                .formatted(marketText, opportunities.size(), buy, sell, approved, watch, top);
    }

    public String evidenceBrief(ScanResult result) {
        return result.opportunities().stream().limit(10)
                .map(item -> "- #%d %s %s confidence %d QA %s risk %s; sector=%s; options=%s; reason=%s"
                        .formatted(item.rank(), item.symbol(), item.action(), item.confidence(), item.qaStatus(), item.riskLevel(),
                                signal(item, "Sector Rotation Agent"), signal(item, "Options Data Agent"), item.reason()))
                .collect(Collectors.joining("\n"));
    }

    private String confirmations(StockOpportunity item) {
        return "sector %s, options %s".formatted(
                signal(item, "Sector Rotation Agent"), signal(item, "Options Data Agent"));
    }

    private String signal(StockOpportunity item, String agentName) {
        if (item.agentSummaries() == null) return "unavailable";
        return item.agentSummaries().stream().filter(agent -> agentName.equals(agent.agentName()))
                .findFirst().map(AgentSummary::signal).orElse("unavailable");
    }
}
