package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.ai.AiReasoningService;

@RestController
@RequestMapping("/api/oi-analysis")
public class OiAnalysisController {
    private final AiReasoningService aiReasoningService;
    private final OiAnalysisStorageService oiAnalysisStorageService;

    public OiAnalysisController(AiReasoningService aiReasoningService, OiAnalysisStorageService oiAnalysisStorageService) {
        this.aiReasoningService = aiReasoningService;
        this.oiAnalysisStorageService = oiAnalysisStorageService;
    }

    @PostMapping("/ai")
    OiTrendAiResponse analyze(@RequestBody OiTrendAiRequest request) {
        return aiReasoningService.analyzeOiTrend(request).orElseGet(() -> deterministic(request));
    }

    @PostMapping("/latest")
    OiAnalysisSnapshot saveLatest(@RequestBody OiAnalysisSaveRequest request) {
        return oiAnalysisStorageService.save(request);
    }

    @GetMapping("/latest")
    OiAnalysisSnapshot latest() {
        return oiAnalysisStorageService.latestToday();
    }

    private OiTrendAiResponse deterministic(OiTrendAiRequest request) {
        String symbol = request == null || request.symbol() == null || request.symbol().isBlank()
                ? "UNKNOWN"
                : request.symbol().trim().toUpperCase();
        double oiChangePercent = request == null || request.changePercent() == null ? 0 : request.changePercent();
        long oiChange = request == null || request.changeInOi() == null ? 0 : request.changeInOi();
        boolean risingOi = oiChange > 0 || oiChangePercent > 0;
        String verdict = risingOi ? "WAIT" : "WAIT";
        String opportunity = "Watch only";
        String buildup = risingOi ? "OI buildup" : oiChange < 0 || oiChangePercent < 0 ? "OI unwinding" : "flat OI";
        String priceNote = request != null && (request.currentPrice() != null || request.underlyingValue() != null)
                ? "Price is available, but buy/sell direction still needs live price trend confirmation."
                : "Price is missing, so buy/sell direction cannot be confirmed from OI alone.";
        return new OiTrendAiResponse(
                symbol,
                verdict,
                opportunity,
                symbol + " is trending because its open interest shows " + buildup + " today. Treat it as watchlist evidence until price confirms direction.",
                List.of(
                        "OI change: " + oiChange + " / " + round(oiChangePercent) + "%.",
                        priceNote
                ),
                List.of(
                        "OI alone cannot separate fresh longs from fresh shorts without price movement.",
                        "Confirm with current price, VWAP/EMA trend, volume, and market direction before taking a position."
                ),
                45,
                "deterministic-fallback",
                OffsetDateTime.now()
        );
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
