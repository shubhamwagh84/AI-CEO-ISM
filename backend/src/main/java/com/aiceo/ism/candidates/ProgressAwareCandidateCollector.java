package com.aiceo.ism.candidates;

import java.util.List;
import java.util.function.BiConsumer;

import com.aiceo.ism.stocks.Stock;

public interface ProgressAwareCandidateCollector extends CandidateCollector {
    List<Candidate> collect(List<Stock> stocks, BiConsumer<Integer, String> progressConsumer);
}
