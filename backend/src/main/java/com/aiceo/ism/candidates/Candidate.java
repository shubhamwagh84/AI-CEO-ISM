package com.aiceo.ism.candidates;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.aiceo.ism.stocks.Stock;

public class Candidate {
    private final Stock stock;
    private final Set<CandidateSource> sources = new LinkedHashSet<>();
    private final List<String> reasons = new ArrayList<>();

    public Candidate(Stock stock, CandidateSource source, String reason) {
        this.stock = stock;
        addSource(source, reason);
    }

    public Stock stock() {
        return stock;
    }

    public List<CandidateSource> sources() {
        return List.copyOf(sources);
    }

    public List<String> reasons() {
        return List.copyOf(reasons);
    }

    public Candidate addSource(CandidateSource source, String reason) {
        sources.add(source);
        if (reason != null && !reason.isBlank()) {
            reasons.add(reason);
        }
        return this;
    }

    public Candidate merge(Candidate other) {
        other.sources().forEach(source -> addSource(source, null));
        other.reasons().forEach(reason -> addSource(null, reason));
        sources.remove(null);
        return this;
    }
}
