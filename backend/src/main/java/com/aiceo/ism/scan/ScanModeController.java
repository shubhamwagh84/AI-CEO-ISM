package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/scan/modes")
public class ScanModeController {
    @GetMapping
    ScanModesResponse modes() {
        return new ScanModesResponse(
                List.of(
                        new ScanModeInfo(
                                "INTRADAY",
                                "Intraday",
                                "active",
                                "Live MVP mode. CEO, configured stock universe, technical, volume, liquidity, risk, sector, catalyst, QA, and ranking agents focus on today's opportunities."
                        ),
                        new ScanModeInfo(
                                "LONG_TERM",
                                "Long term",
                                "reserved",
                                "Future mode for 1 year to 5 year company-quality, fundamentals, trend, and thesis analysis."
                        ),
                        new ScanModeInfo(
                                "FUTURE_TREND",
                                "Future trend",
                                "reserved",
                                "Future mode for sector themes, emerging narratives, and longer-horizon opportunity discovery."
                        )
                ),
                OffsetDateTime.now()
        );
    }

    private record ScanModesResponse(List<ScanModeInfo> modes, OffsetDateTime updatedAt) {
    }

    private record ScanModeInfo(String code, String label, String status, String description) {
    }
}
