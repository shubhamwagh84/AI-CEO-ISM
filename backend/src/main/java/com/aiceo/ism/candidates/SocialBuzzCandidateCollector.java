package com.aiceo.ism.candidates;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.aiceo.ism.signals.SocialSignalResponse;
import com.aiceo.ism.signals.SocialSignalService;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;

@Component
public class SocialBuzzCandidateCollector implements CandidateCollector {
    private final SocialSignalService socialSignalService;
    private final AppSettingsService appSettingsService;
    private final int maxSourceChecks;

    public SocialBuzzCandidateCollector(
            SocialSignalService socialSignalService,
            AppSettingsService appSettingsService,
            @Value("${app.candidates.social.max-source-checks:5}") int maxSourceChecks
    ) {
        this.socialSignalService = socialSignalService;
        this.appSettingsService = appSettingsService;
        this.maxSourceChecks = Math.max(0, maxSourceChecks);
    }

    @Override
    public List<Candidate> collect(List<Stock> stocks) {
        return stocks.stream()
                .limit(maxSourceChecks())
                .map(stock -> new CandidateSignal(stock, socialSignalService.signal(stock.symbol())))
                .filter(candidate -> isPromotable(candidate.signal()))
                .map(candidate -> new Candidate(
                        candidate.stock(),
                        CandidateSource.SOCIAL_BUZZ,
                        "Approved social source returned " + candidate.signal().sentiment().toLowerCase() + " caution-weighted buzz."
                ))
                .toList();
    }

    private int maxSourceChecks() {
        return Math.max(0, appSettingsService.intValue("signals.social-max-source-checks", maxSourceChecks));
    }

    private boolean isPromotable(SocialSignalResponse signal) {
        if (!"public-social".equalsIgnoreCase(signal.sourceStatus())) {
            return false;
        }
        if ("Neutral".equalsIgnoreCase(signal.sentiment())) {
            return false;
        }
        return "fresh".equalsIgnoreCase(signal.freshness()) || "recent".equalsIgnoreCase(signal.freshness());
    }

    private record CandidateSignal(Stock stock, SocialSignalResponse signal) {
    }
}
