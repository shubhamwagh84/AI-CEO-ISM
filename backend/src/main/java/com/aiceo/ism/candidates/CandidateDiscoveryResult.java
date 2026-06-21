package com.aiceo.ism.candidates;

import java.util.List;

public record CandidateDiscoveryResult(
        List<Candidate> candidates,
        List<CandidateDiscoveryAudit> audits
) {
}
