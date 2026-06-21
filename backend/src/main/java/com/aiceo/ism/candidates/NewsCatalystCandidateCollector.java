package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.aiceo.ism.signals.NewsSignalResponse;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;

@Component
public class NewsCatalystCandidateCollector implements ProgressAwareCandidateCollector, CandidateDiscoveryAuditProvider {
    private final com.aiceo.ism.signals.NewsSignalService newsSignalService;
    private final AppSettingsService appSettingsService;
    private final int maxSourceChecks;

    public NewsCatalystCandidateCollector(
            com.aiceo.ism.signals.NewsSignalService newsSignalService,
            AppSettingsService appSettingsService,
            @Value("${app.candidates.news.max-source-checks:8}") int maxSourceChecks
    ) {
        this.newsSignalService = newsSignalService;
        this.appSettingsService = appSettingsService;
        this.maxSourceChecks = Math.max(0, maxSourceChecks);
    }

    @Override
    public List<Candidate> collect(List<Stock> stocks) {
        return collect(stocks, (progressPercent, message) -> {
        });
    }

    @Override
    public List<Candidate> collect(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer) {
        int cap = maxSourceChecks();
        List<Stock> checkedStocks = stocks.stream().limit(cap).toList();
        List<Candidate> candidates = new ArrayList<>();
        int total = Math.max(1, checkedStocks.size());

        for (int index = 0; index < checkedStocks.size(); index++) {
            Stock stock = checkedStocks.get(index);
            NewsSignalResponse signal = newsSignalService.signal(stock.symbol());
            if (isTradableCatalyst(signal)) {
                candidates.add(new Candidate(
                        stock,
                        CandidateSource.NEWS_CATALYST,
                        "Fresh " + signal.sentiment().toLowerCase() + " public news signal found from "
                                + signal.items().size() + " source item(s)."
                ));
            }
            progressConsumer.accept(
                    (index + 1) * 100 / total,
                    "News catalyst checked " + (index + 1) + "/" + checkedStocks.size() + " stocks."
            );
        }

        if (stocks.size() > checkedStocks.size()) {
            progressConsumer.accept(100, "News catalyst source checks capped at " + checkedStocks.size()
                    + " stocks to protect scan speed.");
        }
        return candidates;
    }

    private boolean isTradableCatalyst(NewsSignalResponse signal) {
        if (!"public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return false;
        }
        if ("Neutral".equalsIgnoreCase(signal.sentiment())) {
            return false;
        }
        return "fresh".equalsIgnoreCase(signal.freshness()) || "recent".equalsIgnoreCase(signal.freshness());
    }

    @Override
    public CandidateDiscoveryAudit audit(List<Stock> stocks, List<Candidate> promotedCandidates, String collectorName) {
        int checked = Math.min(stocks.size(), maxSourceChecks());
        boolean capped = stocks.size() > checked;
        return new CandidateDiscoveryAudit(
                collectorName,
                "news",
                stocks.size(),
                checked,
                promotedCandidates.size(),
                capped,
                "public-rss",
                "News checked " + checked + "/" + stocks.size() + " stocks, "
                        + promotedCandidates.size() + " promoted"
                        + (capped ? " (capped for scan speed)." : ".")
        );
    }

    private int maxSourceChecks() {
        return Math.max(0, appSettingsService.intValue("signals.news-max-source-checks", maxSourceChecks));
    }
}
