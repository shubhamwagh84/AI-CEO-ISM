package com.aiceo.ism.signals;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;

@RestController
@RequestMapping("/api")
public class SignalController {
    private final NewsSignalService newsSignalService;
    private final ResearchSignalService researchSignalService;
    private final SocialSignalService socialSignalService;
    private final SignalSourceConfigurationService signalSourceConfigurationService;
    private final AuthService authService;

    public SignalController(
            NewsSignalService newsSignalService,
            ResearchSignalService researchSignalService,
            SocialSignalService socialSignalService,
            SignalSourceConfigurationService signalSourceConfigurationService,
            AuthService authService
    ) {
        this.newsSignalService = newsSignalService;
        this.researchSignalService = researchSignalService;
        this.socialSignalService = socialSignalService;
        this.signalSourceConfigurationService = signalSourceConfigurationService;
        this.authService = authService;
    }

    @GetMapping("/news/{symbol}")
    NewsSignalResponse news(@PathVariable("symbol") String symbol) {
        return newsSignalService.signal(symbol);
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
}
