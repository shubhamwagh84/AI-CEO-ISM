package com.aiceo.ism.candidates;

import java.util.List;

import org.springframework.stereotype.Component;

import com.aiceo.ism.stocks.Stock;

@Component
public class SectorMomentumCandidateCollector implements CandidateCollector {
    @Override
    public List<Candidate> collect(List<Stock> stocks) {
        return stocks.stream()
                .filter(stock -> stock.sector().equals("Banking") || stock.sector().equals("Auto"))
                .map(stock -> new Candidate(
                        stock,
                        CandidateSource.SECTOR_MOMENTUM,
                        "Sector momentum signal included this stock for intraday review."
                ))
                .toList();
    }
}
