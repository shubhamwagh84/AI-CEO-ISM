package com.aiceo.ism.candidates;

import java.util.List;

import com.aiceo.ism.stocks.Stock;

public interface CandidateDiscoveryAuditProvider {
    CandidateDiscoveryAudit audit(List<Stock> stocks, List<Candidate> promotedCandidates, String collectorName);
}
