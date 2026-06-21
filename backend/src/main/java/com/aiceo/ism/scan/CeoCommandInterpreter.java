package com.aiceo.ism.scan;

import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiCommandIntent;
import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.settings.AppSettingsService;

@Service
public class CeoCommandInterpreter {
    private final AiReasoningService aiReasoningService;
    private final AppSettingsService appSettingsService;

    public CeoCommandInterpreter(AiReasoningService aiReasoningService, AppSettingsService appSettingsService) {
        this.aiReasoningService = aiReasoningService;
        this.appSettingsService = appSettingsService;
    }

    public ScanCommandIntent interpret(ScanRequest request) {
        String command = request.normalizedCommand();
        int fallbackLimit = configuredLimit(request.requestedLimit());
        return aiReasoningService.interpretCommand(command, fallbackLimit)
                .map(intent -> toScanCommandIntent(command, fallbackLimit, intent))
                .orElseGet(() -> new ScanCommandIntent(
                        command,
                        "INTRADAY",
                        fallbackLimit,
                        "ANY",
                        "Deterministic CEO parser interpreted the request as an intraday scan.",
                        false
                ));
    }

    private ScanCommandIntent toScanCommandIntent(String command, int fallbackLimit, AiCommandIntent intent) {
        int limit = configuredLimit(intent.limit() <= 0 ? fallbackLimit : intent.limit());
        String scanType = intent.scanType().equals("INTRADAY") ? "INTRADAY" : "INTRADAY";
        return new ScanCommandIntent(
                command,
                scanType,
                limit,
                intent.riskPreference(),
                intent.explanation(),
                true
        );
    }

    private int configuredLimit(int requestedLimit) {
        int maxLimit = appSettingsService.intValue("scanner.max-result-limit", 500);
        int defaultLimit = appSettingsService.intValue("scanner.default-result-limit", 50);
        int effective = requestedLimit <= 0 ? defaultLimit : requestedLimit;
        return Math.max(1, Math.min(Math.max(1, maxLimit), effective));
    }
}
