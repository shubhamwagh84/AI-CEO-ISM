package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.springframework.stereotype.Component;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.stocks.Stock;

@Component
public class UnusualActivityCandidateCollector implements ProgressAwareCandidateCollector {
    private final MarketDataProvider marketDataProvider;

    public UnusualActivityCandidateCollector(MarketDataProvider marketDataProvider) {
        this.marketDataProvider = marketDataProvider;
    }

    @Override
    public List<Candidate> collect(List<Stock> stocks) {
        return collect(stocks, (progressPercent, message) -> {
        });
    }

    @Override
    public List<Candidate> collect(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer) {
        List<Candidate> candidates = new ArrayList<>();
        int total = Math.max(1, stocks.size());
        for (int index = 0; index < stocks.size(); index++) {
            Stock stock = stocks.get(index);
            try {
                IntradaySnapshot snapshot = marketDataProvider.intradaySnapshot(stock);
                if (hasUnusualActivity(snapshot)) {
                    candidates.add(new Candidate(
                            stock,
                            CandidateSource.UNUSUAL_ACTIVITY,
                            unusualActivityReason(snapshot)
                    ));
                }
            } catch (RuntimeException ignored) {
            }
            int progress = (index + 1) * 100 / total;
            progressConsumer.accept(progress, "Unusual activity checked " + (index + 1) + "/" + stocks.size() + " stocks.");
        }
        return candidates;
    }

    private boolean hasUnusualActivity(IntradaySnapshot snapshot) {
        double movePercent = Math.abs(snapshot.currentPrice() - snapshot.previousClose()) / snapshot.previousClose() * 100;
        double rangePercent = (snapshot.high() - snapshot.low()) / snapshot.currentPrice() * 100;
        return snapshot.relativeVolume() >= 1.8 || movePercent >= 1.5 || rangePercent >= 3.5;
    }

    private String unusualActivityReason(IntradaySnapshot snapshot) {
        double movePercent = Math.abs(snapshot.currentPrice() - snapshot.previousClose()) / snapshot.previousClose() * 100;
        double rangePercent = (snapshot.high() - snapshot.low()) / snapshot.currentPrice() * 100;
        return "Unusual activity: relative volume "
                + snapshot.relativeVolume()
                + "x, price move "
                + round(movePercent)
                + "%, intraday range "
                + round(rangePercent)
                + "%.";
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
