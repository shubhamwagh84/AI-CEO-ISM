package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/scan")
public class ReservedScanModeController {
    @PostMapping("/long-term")
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    ReservedScanModeResponse longTerm() {
        return reserved(
                "LONG_TERM",
                "Long-term mode is reserved for future company-quality, fundamentals, valuation, trend, and 1 to 5 year thesis agents."
        );
    }

    @PostMapping("/future-trend")
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    ReservedScanModeResponse futureTrend() {
        return reserved(
                "FUTURE_TREND",
                "Future-trend mode is reserved for sector narratives, macro themes, emerging technology, and longer-horizon opportunity agents."
        );
    }

    private ReservedScanModeResponse reserved(String mode, String message) {
        return new ReservedScanModeResponse(
                mode,
                "reserved",
                message,
                List.of(
                        "Intraday mode remains the active MVP.",
                        "Future mode will require separate data sources, evaluation rules, and risk language.",
                        "The current endpoint is intentionally non-trading and does not produce stock recommendations."
                ),
                OffsetDateTime.now()
        );
    }

    private record ReservedScanModeResponse(
            String mode,
            String status,
            String message,
            List<String> requirements,
            OffsetDateTime updatedAt
    ) {
    }
}
