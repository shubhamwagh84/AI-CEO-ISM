package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import org.springframework.stereotype.Service;

import com.aiceo.ism.stocks.Stock;

@Service
public class CandidateDiscoveryService {
    public List<Candidate> discover(List<Stock> stocks) {
        return discover(stocks, (progressPercent, message) -> {
        });
    }

    public List<Candidate> discover(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer) {
        return discoverWithAudit(stocks, progressConsumer).candidates();
    }

    public CandidateDiscoveryResult discoverWithAudit(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer) {
        return discoverWithAudit(stocks, progressConsumer, CandidateSource.SCAN_UNIVERSE);
    }

    public CandidateDiscoveryResult discoverWithAudit(
            List<Stock> stocks,
            BiConsumer<Integer, String> progressConsumer,
            CandidateSource source
    ) {
        BiConsumer<Integer, String> progress = progressConsumer == null ? (progressPercent, message) -> {
        } : progressConsumer;
        CandidateSource candidateSource = source == null ? CandidateSource.SCAN_UNIVERSE : source;

        List<Candidate> candidates = new ArrayList<>();
        if (stocks != null) {
            for (Stock stock : stocks) {
                candidates.add(new Candidate(
                        stock,
                        candidateSource,
                        candidateSource == CandidateSource.CUSTOM_SYMBOL
                                ? "Included from the user's custom symbol list for full specialist analysis."
                                : "Included from the Dynamic Universe shortlist for full specialist analysis."
                ));
            }
        }

        progress.accept(100, "Created " + candidates.size() + " full-analysis candidate(s).");
        return new CandidateDiscoveryResult(candidates, List.of());
    }
}
