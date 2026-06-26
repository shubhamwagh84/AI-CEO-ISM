package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.ai.AiAgentRunRepository;

@RestController
@RequestMapping("/api/scan/verification")
public class ScanVerificationController {
    private final ScanService scanService;
    private final AiAgentRunRepository aiAgentRunRepository;

    public ScanVerificationController(ScanService scanService, AiAgentRunRepository aiAgentRunRepository) {
        this.scanService = scanService;
        this.aiAgentRunRepository = aiAgentRunRepository;
    }

    @GetMapping("/latest")
    ScanVerification latest() {
        ScanResult result = scanService.latestResult();
        List<String> checks = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (result.scanId() == null || result.opportunities().isEmpty()) {
            warnings.add("No completed scan result is available yet.");
            return new ScanVerification("empty", result.scanId(), 0, 0, 0, checks, warnings, OffsetDateTime.now());
        }

        checks.add("Scan result exists with " + result.opportunities().size() + " opportunity row(s).");
        checks.add("CEO orchestration has " + result.orchestrationSteps().size() + " visible step(s).");
        if (result.ceoSummary() == null || result.ceoSummary().isBlank()) {
            warnings.add("CEO summary is not available, usually because AI is disabled, unavailable, or budget was reached.");
        } else {
            checks.add("CEO summary is present.");
        }

        long rowsWithAgents = result.opportunities().stream()
                .filter(item -> item.agentSummaries() != null && item.agentSummaries().size() >= 8)
                .count();
        if (rowsWithAgents == result.opportunities().size()) {
            checks.add("Every opportunity has specialist agent summaries.");
        } else {
            warnings.add("Some opportunity rows have missing specialist agent summaries.");
        }

        long liveRows = result.opportunities().stream()
                .filter(item -> isLiveSource(item.sourceStatus()))
                .count();
        if (liveRows == result.opportunities().size()) {
            checks.add("Every opportunity row is backed by live market data.");
        } else {
            warnings.add((result.opportunities().size() - liveRows) + " opportunity row(s) are not marked live.");
        }

        long rowsWithCoreLiveAgents = result.opportunities().stream()
                .filter(item -> item.agentSummaries() != null && item.agentSummaries().stream()
                        .filter(agent -> List.of(
                                "Market Context Agent",
                                "Technical Analysis Agent",
                                "Volume & Liquidity Agent",
                                "Risk Management Agent"
                        ).contains(agent.agentName()))
                        .allMatch(agent -> isLiveSource(agent.sourceStatus())))
                .count();
        if (rowsWithCoreLiveAgents == result.opportunities().size()) {
            checks.add("Core market, technical, volume, and risk agents are live for every opportunity.");
        } else {
            warnings.add("Some opportunity rows do not have live core agent evidence.");
        }

        int aiRunCount = aiAgentRunRepository.byScan(result.scanId()).size();
        if (aiRunCount > 0) {
            checks.add("AI audit history is stored for this scan.");
        } else {
            warnings.add("No AI audit rows were stored for this scan.");
        }

        String status = warnings.isEmpty() ? "passed" : "attention";
        return new ScanVerification(
                status,
                result.scanId(),
                result.opportunities().size(),
                result.orchestrationSteps().size(),
                aiRunCount,
                checks,
                warnings,
                OffsetDateTime.now()
        );
    }

    private record ScanVerification(
            String status,
            String scanId,
            int resultCount,
            int orchestrationStepCount,
            int aiRunCount,
            List<String> checks,
            List<String> warnings,
            OffsetDateTime checkedAt
    ) {
    }

    private boolean isLiveSource(String sourceStatus) {
        return sourceStatus != null && sourceStatus.toLowerCase().startsWith("live");
    }
}
