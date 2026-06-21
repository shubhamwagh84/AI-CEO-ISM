package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.springframework.stereotype.Service;

import com.aiceo.ism.stocks.Stock;

@Service
public class CandidateDiscoveryService {
    private final List<CandidateCollector> collectors;

    public CandidateDiscoveryService(List<CandidateCollector> collectors) {
        this.collectors = collectors;
    }

    public List<Candidate> discover(List<Stock> stocks) {
        return discover(stocks, (progressPercent, message) -> {
        });
    }

    public List<Candidate> discover(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer) {
        return discoverWithAudit(stocks, progressConsumer).candidates();
    }

    public CandidateDiscoveryResult discoverWithAudit(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer) {
        BiConsumer<Integer, String> progress = progressConsumer == null ? (progressPercent, message) -> {
        } : progressConsumer;
        Map<String, Candidate> merged = new LinkedHashMap<>();
        List<CandidateDiscoveryAudit> audits = new ArrayList<>();

        for (int collectorIndex = 0; collectorIndex < collectors.size(); collectorIndex++) {
            CandidateCollector collector = collectors.get(collectorIndex);
            String collectorName = collectorName(collector);
            int collectorStart = collectorIndex * 100 / collectors.size();
            int collectorEnd = (collectorIndex + 1) * 100 / collectors.size();
            progress.accept(collectorStart, "Running " + collectorName + ".");
            List<Candidate> candidates = collectWithProgress(stocks, collector, collectorName, collectorStart, collectorEnd, progress);
            for (Candidate candidate : candidates) {
                String symbol = candidate.stock().symbol();
                Candidate existing = merged.get(symbol);
                if (existing == null) {
                    merged.put(symbol, candidate);
                } else {
                    existing.merge(candidate);
                }
            }
            audits.add(audit(collector, stocks, candidates, collectorName));
            progress.accept(collectorEnd, collectorName + " completed.");
        }

        progress.accept(98, "Filling baseline scan universe candidates.");
        for (Stock stock : stocks) {
            merged.putIfAbsent(
                    stock.symbol(),
                    new Candidate(
                            stock,
                            CandidateSource.SCAN_UNIVERSE,
                            "Included from the requested scan universe so the CEO ranking can fill the requested result count."
                    )
            );
        }

        return new CandidateDiscoveryResult(new ArrayList<>(merged.values()), audits);
    }

    private CandidateDiscoveryAudit audit(
            CandidateCollector collector,
            List<Stock> stocks,
            List<Candidate> promotedCandidates,
            String collectorName
    ) {
        if (collector instanceof CandidateDiscoveryAuditProvider auditProvider) {
            return auditProvider.audit(stocks, promotedCandidates, collectorName);
        }
        return new CandidateDiscoveryAudit(
                collectorName,
                "scanner",
                stocks.size(),
                stocks.size(),
                promotedCandidates.size(),
                false,
                "internal",
                collectorName + " checked " + stocks.size() + " stocks and promoted "
                        + promotedCandidates.size() + " candidate(s)."
        );
    }

    private List<Candidate> collectWithProgress(
            List<Stock> stocks,
            CandidateCollector collector,
            String collectorName,
            int collectorStart,
            int collectorEnd,
            BiConsumer<Integer, String> progress
    ) {
        if (collector instanceof ProgressAwareCandidateCollector progressAwareCollector) {
            return progressAwareCollector.collect(stocks, (collectorProgress, message) -> {
                int boundedCollectorProgress = Math.max(0, Math.min(100, collectorProgress));
                int mappedProgress = collectorStart
                        + (collectorEnd - collectorStart) * boundedCollectorProgress / 100;
                progress.accept(mappedProgress, message);
            });
        }
        return collector.collect(stocks);
    }

    private String collectorName(CandidateCollector collector) {
        String simpleName = collector.getClass().getSimpleName()
                .replace("CandidateCollector", "")
                .replaceAll("([a-z])([A-Z])", "$1 $2");
        return simpleName.isBlank() ? "candidate collector" : simpleName;
    }
}
