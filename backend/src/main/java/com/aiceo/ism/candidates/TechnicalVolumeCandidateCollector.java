package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.springframework.stereotype.Component;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.stocks.Stock;

@Component
public class TechnicalVolumeCandidateCollector implements ProgressAwareCandidateCollector {
    private final MarketDataProvider marketDataProvider;

    public TechnicalVolumeCandidateCollector(MarketDataProvider marketDataProvider) {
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
                if (passesTechnicalVolume(snapshot)) {
                    candidates.add(new Candidate(
                            stock,
                            CandidateSource.TECHNICAL_VOLUME,
                            technicalReason(snapshot)
                    ));
                }
            } catch (RuntimeException ignored) {
            }
            int progress = (index + 1) * 100 / total;
            progressConsumer.accept(progress, "Technical volume checked " + (index + 1) + "/" + stocks.size() + " stocks.");
        }
        return candidates;
    }

    private boolean passesTechnicalVolume(IntradaySnapshot snapshot) {
        return snapshot.currentPrice() > snapshot.vwap()
                && snapshot.ema9() > snapshot.ema20()
                && snapshot.relativeVolume() >= 1.2
                && snapshot.rsi() >= 50
                && snapshot.rsi() <= 70;
    }

    private String technicalReason(IntradaySnapshot snapshot) {
        return "Price above VWAP, EMA 9 above EMA 20, RSI "
                + snapshot.rsi()
                + ", relative volume "
                + snapshot.relativeVolume()
                + "x.";
    }
}
