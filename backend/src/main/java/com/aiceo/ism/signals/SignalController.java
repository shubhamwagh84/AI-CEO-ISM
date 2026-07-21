package com.aiceo.ism.signals;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;

@RestController
@RequestMapping("/api")
public class SignalController {
    private final NewsSignalService newsSignalService;
    private final NewsDashboardService newsDashboardService;
    private final MarketNewsIntelligenceService marketNewsIntelligenceService;
    private final TrendingNewsService trendingNewsService;
    private final ResearchSignalService researchSignalService;
    private final SocialSignalService socialSignalService;
    private final SignalSourceConfigurationService signalSourceConfigurationService;
    private final AuthService authService;

    public SignalController(
            NewsSignalService newsSignalService,
            NewsDashboardService newsDashboardService,
            MarketNewsIntelligenceService marketNewsIntelligenceService,
            TrendingNewsService trendingNewsService,
            ResearchSignalService researchSignalService,
            SocialSignalService socialSignalService,
            SignalSourceConfigurationService signalSourceConfigurationService,
            AuthService authService
    ) {
        this.newsSignalService = newsSignalService;
        this.newsDashboardService = newsDashboardService;
        this.marketNewsIntelligenceService = marketNewsIntelligenceService;
        this.trendingNewsService = trendingNewsService;
        this.researchSignalService = researchSignalService;
        this.socialSignalService = socialSignalService;
        this.signalSourceConfigurationService = signalSourceConfigurationService;
        this.authService = authService;
    }

    @GetMapping("/news/{symbol}")
    NewsSignalResponse news(@PathVariable("symbol") String symbol) {
        return newsSignalService.signal(symbol);
    }

    @GetMapping("/news-dashboard")
    NewsDashboardResponse newsDashboard(
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "symbols", required = false) String symbols
    ) {
        return marketNewsIntelligenceService.dashboard(limit, symbols);
    }

    @GetMapping("/news/recommendations")
    MarketNewsRecommendationResponse newsRecommendations() {
        return marketNewsIntelligenceService.recommendations();
    }

    @GetMapping("/news/trending-dashboard")
    TrendingNewsDashboardResponse trendingNewsDashboard(
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "symbols", required = false) String symbols,
            @RequestParam(value = "oiSymbols", required = false) String oiSymbols,
            @RequestParam(value = "sources", required = false) String sources
    ) {
        return trendingNewsService.dashboard(limit, symbols, oiSymbols, sources);
    }

    @PostMapping("/news/trending-dashboard")
    TrendingNewsDashboardResponse trendingNewsDashboardPost(@RequestBody TrendingNewsDashboardRequest request) {
        return trendingNewsService.dashboard(request.limit(), request.symbols(), request.oiSymbols(), request.sources());
    }

    @GetMapping("/news/ingest")
    SignalIngestionRun ingestNews() {
        return marketNewsIntelligenceService.run("manual");
    }

    @GetMapping("/research/{symbol}")
    ResearchSignalResponse research(@PathVariable("symbol") String symbol) {
        return researchSignalService.signal(symbol);
    }

    @GetMapping("/signals/configuration")
    SignalSourceConfigurationService.SignalSourceConfiguration sourceConfiguration(
            @RequestHeader("Authorization") String authorization
    ) {
        authService.requireAdmin(authorization);
        return signalSourceConfigurationService.status();
    }

    @GetMapping("/sentiment/{symbol}")
    SocialSignalResponse sentiment(@PathVariable("symbol") String symbol) {
        return socialSignalService.signal(symbol);
    }

    @GetMapping("/risk/{symbol}")
    Map<String, Object> risk(@PathVariable("symbol") String symbol) {
        return Map.of(
                "symbol", symbol.toUpperCase(),
                "sourceStatus", "unavailable",
                "riskLevel", "Unavailable",
                "riskRewardRatio", "-",
                "summary", "Standalone risk endpoint is not connected to a live risk source. Use the latest scan opportunity details for calculated risk.",
                "lastUpdated", java.time.OffsetDateTime.now().toString()
        );
    }

    public record TrendingNewsDashboardRequest(
            Integer limit,
            String symbols,
            String oiSymbols,
            String sources
    ) {
    }
}
