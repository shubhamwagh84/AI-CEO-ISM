package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.List;

import com.aiceo.ism.candidates.CandidateDiscoveryAudit;
import com.aiceo.ism.market.MarketContext;

public record ScanResult(
        String scanId,
        String status,
        ScanMetadata metadata,
        int stocksScanned,
        String dataProvider,
        MarketContext marketContext,
        List<StockOpportunity> opportunities,
        OffsetDateTime lastUpdated,
        List<CandidateDiscoveryAudit> discoveryAudits,
        ScanUniverseAudit universeAudit,
        List<ScanOrchestrationStep> orchestrationSteps,
        String ceoSummary,
        String disclaimer
) {
    public ScanResult {
        opportunities = opportunities == null ? List.of() : opportunities;
        discoveryAudits = discoveryAudits == null ? List.of() : discoveryAudits;
        orchestrationSteps = orchestrationSteps == null ? List.of() : orchestrationSteps;
    }

    public ScanResult(
            String scanId,
            String status,
            ScanMetadata metadata,
            int stocksScanned,
            String dataProvider,
            MarketContext marketContext,
            List<StockOpportunity> opportunities,
            OffsetDateTime lastUpdated,
            String disclaimer
    ) {
        this(scanId, status, metadata, stocksScanned, dataProvider, marketContext, opportunities, lastUpdated, List.of(), null, List.of(), null, disclaimer);
    }
}
