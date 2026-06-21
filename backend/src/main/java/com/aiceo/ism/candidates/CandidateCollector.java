package com.aiceo.ism.candidates;

import java.util.List;

import com.aiceo.ism.stocks.Stock;

public interface CandidateCollector {
    List<Candidate> collect(List<Stock> stocks);
}
