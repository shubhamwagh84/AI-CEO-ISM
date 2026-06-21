package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.aiceo.ism.signals.ResearchSignalResponse;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;

@Component
public class ResearchAnnouncementCandidateCollector implements ProgressAwareCandidateCollector, CandidateDiscoveryAuditProvider {
    private final com.aiceo.ism.signals.ResearchSignalService researchSignalService;
    private final AppSettingsService appSettingsService;
    private final int maxSourceChecks;

    public ResearchAnnouncementCandidateCollector(
            com.aiceo.ism.signals.ResearchSignalService researchSignalService,
            AppSettingsService appSettingsService,
            @Value("${app.candidates.research.max-source-checks:8}") int maxSourceChecks
    ) {
        this.researchSignalService = researchSignalService;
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
            ResearchSignalResponse signal = researchSignalService.signal(stock.symbol());
            if (isCollectedAnnouncement(signal)) {
                candidates.add(new Candidate(
                        stock,
                        CandidateSource.RESEARCH_ANNOUNCEMENT,
                        "Collected " + signal.researchBias().toLowerCase() + " research/announcement signal found from "
                                + signal.items().size() + " source item(s)."
                ));
            }
            progressConsumer.accept(
                    (index + 1) * 100 / total,
                    "Research announcement checked " + (index + 1) + "/" + checkedStocks.size() + " stocks."
            );
        }

        if (stocks.size() > checkedStocks.size()) {
            progressConsumer.accept(100, "Research announcement source checks capped at " + checkedStocks.size()
                    + " stocks to protect scan speed.");
        }
        return candidates;
    }

    private boolean isCollectedAnnouncement(ResearchSignalResponse signal) {
        if (!"public-rss".equalsIgnoreCase(signal.sourceStatus())
                && !"official-ingested".equalsIgnoreCase(signal.sourceStatus())) {
            return false;
        }
        if ("Verification Needed".equalsIgnoreCase(signal.researchBias())) {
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
                "research",
                stocks.size(),
                checked,
                promotedCandidates.size(),
                capped,
                "official-ingested/public-rss",
                "Research checked " + checked + "/" + stocks.size() + " stocks, "
                        + promotedCandidates.size() + " promoted"
                        + (capped ? " (official links are evidence only; capped for scan speed)." : " (official links are evidence only).")
        );
    }

    private int maxSourceChecks() {
        return Math.max(0, appSettingsService.intValue("signals.research-max-source-checks", maxSourceChecks));
    }
}
