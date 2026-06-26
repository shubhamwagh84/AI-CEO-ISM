package com.aiceo.ism.scan;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;

@Service
public class CeoRankingService {
    public List<StockOpportunity> rank(List<StockOpportunity> opportunities, int limit) {
        return rankAll(opportunities).stream()
                .limit(limit)
                .toList();
    }

    public List<StockOpportunity> rankAll(List<StockOpportunity> opportunities) {
        List<StockOpportunity> ranked = opportunities.stream()
                .sorted(Comparator
                        .comparingInt(StockOpportunity::confidence).reversed()
                        .thenComparing(this::qaPriority)
                        .thenComparing(this::riskPriority)
                        .thenComparing(StockOpportunity::symbol))
                .toList();

        return IntStream.range(0, ranked.size())
                .mapToObj(index -> withRank(ranked.get(index), index + 1))
                .toList();
    }

    private int qaPriority(StockOpportunity opportunity) {
        return switch (opportunity.qaStatus()) {
            case "Approved" -> 0;
            case "Needs Watch" -> 1;
            default -> 2;
        };
    }

    private int riskPriority(StockOpportunity opportunity) {
        return switch (opportunity.riskLevel()) {
            case "Low" -> 0;
            case "Medium" -> 1;
            default -> 2;
        };
    }

    private StockOpportunity withRank(StockOpportunity item, int rank) {
        return new StockOpportunity(
                rank,
                item.symbol(),
                item.companyName(),
                item.sector(),
                item.exchange(),
                item.action(),
                item.currentPrice(),
                item.entryPrice(),
                item.target1(),
                item.target2(),
                item.stopLoss(),
                item.riskRewardRatio(),
                item.positionSizeSuggestion(),
                item.riskLevel(),
                item.confidence(),
                item.reason(),
                item.qaStatus(),
                item.sourceStatus(),
                item.candidateSources(),
                item.candidateReasons(),
                item.lastUpdated(),
                item.agentSummaries()
        );
    }
}
