package com.aiceo.ism.agents;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.aiceo.ism.ai.AiAgentAnalysis;
import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.signals.NewsSignalResponse;
import com.aiceo.ism.signals.NewsSignalService;
import com.aiceo.ism.signals.SourceItem;

@Component
@Order(55)
public class CatalystAgent implements IntradayAgent {
    private final NewsSignalService newsSignalService;
    private final AiReasoningService aiReasoningService;
    private final AppSettingsService appSettingsService;
    private final int defaultNewsSourceCheckLimit;

    public CatalystAgent(
            NewsSignalService newsSignalService,
            AiReasoningService aiReasoningService,
            AppSettingsService appSettingsService,
            @Value("${app.candidates.news.max-source-checks:8}") int newsSourceCheckLimit
    ) {
        this.newsSignalService = newsSignalService;
        this.aiReasoningService = aiReasoningService;
        this.appSettingsService = appSettingsService;
        this.defaultNewsSourceCheckLimit = Math.max(0, newsSourceCheckLimit);
    }

    @Override
    public AgentSummary analyze(Candidate candidate, IntradayAgentContext context, OffsetDateTime now) {
        IntradaySnapshot snapshot = context.snapshot();
        double priceMovePercent = percentMove(snapshot.currentPrice(), snapshot.previousClose());
        double gapPercent = percentMove(snapshot.open(), snapshot.previousClose());
        boolean hasNews = candidate.sources().contains(CandidateSource.NEWS_CATALYST);
        boolean hasUnusualActivity = candidate.sources().contains(CandidateSource.UNUSUAL_ACTIVITY);
        boolean hasSectorMomentum = candidate.sources().contains(CandidateSource.SECTOR_MOMENTUM);

        AgentSummary news = shouldCheckNewsSource(context, hasNews)
                ? newsInput(candidate, now)
                : skippedNewsInput(candidate, now);
        int score = catalystScore(
                context.action(),
                snapshot.relativeVolume(),
                priceMovePercent,
                gapPercent,
                hasNews,
                hasUnusualActivity,
                hasSectorMomentum,
                news
        );
        String signal = signal(context.action(), score, news);
        String sourceStatus = sourceStatus(news, hasNews);

        List<String> warnings = new ArrayList<>();
        if (!hasNews) {
            warnings.add("No verified news catalyst is attached; catalyst score is mainly live market behavior.");
        }
        if (isConflicting(context.action(), news)) {
            warnings.add("News catalyst conflicts with the proposed " + context.action() + " setup.");
        }
        if (isAligned(context.action(), news)) {
            warnings.add("News catalyst is aligned with the proposed " + context.action() + " setup; still confirm technical and liquidity quality.");
        }
        if (Math.abs(priceMovePercent) > 4.0) {
            warnings.add("Price has already moved sharply, so the setup may be late.");
        }
        if (warnings.isEmpty()) {
            warnings.add("Catalyst still needs technical, liquidity, and QA confirmation before execution.");
        }

        return new AgentSummary(
                "Catalyst Agent",
                signal,
                score,
                sourceStatus,
                summary(signal, hasNews, snapshot.relativeVolume(), priceMovePercent),
                evidence(candidate, snapshot, priceMovePercent, gapPercent, news),
                warnings,
                sourceItems(news),
                now
        );
    }

    private boolean shouldCheckNewsSource(IntradayAgentContext context, boolean hasNews) {
        if (hasNews) {
            return true;
        }
        int limit = Math.max(0, appSettingsService.intValue("signals.news-max-source-checks", defaultNewsSourceCheckLimit));
        return context.candidateIndex() < limit;
    }

    private AgentSummary newsInput(Candidate candidate, OffsetDateTime now) {
        boolean hasNewsCatalyst = candidate.sources().contains(CandidateSource.NEWS_CATALYST);
        NewsSignalResponse signal = newsSignalService.signal(candidate.stock().symbol(), candidate.stock().companyName());
        boolean hasItems = signal != null && signal.items() != null && !signal.items().isEmpty();
        AiAgentAnalysis aiAnalysis = hasItems ? aiReasoningService.analyzeNews(candidate, signal).orElse(null) : null;
        return new AgentSummary(
                "News Source Input",
                aiAnalysis == null ? signal == null ? "Neutral" : signal.sentiment() : aiAnalysis.signal(),
                signal == null ? 5 : clamp(newsScore(signal) + (aiAnalysis == null ? 0 : aiAnalysis.scoreAdjustment())),
                signal == null ? "unavailable" : signal.sourceStatus(),
                aiAnalysis != null
                        ? aiAnalysis.summary()
                        : hasItems
                        ? signal.summary()
                        : "No symbol-matched public news evidence was collected for this stock.",
                hasItems
                        ? sourceEvidence("News", signal.items(), aiAnalysis)
                        : List.of(hasNewsCatalyst ? "Candidate entered through NEWS_CATALYST, but no source item is currently available." : "No active news catalyst source attached to this candidate."),
                hasItems
                        ? sourceWarnings(signal.sourceStatus(), aiAnalysis)
                        : List.of("No collected news evidence; Catalyst will not invent a news event."),
                signal == null || signal.items() == null ? List.of() : signal.items(),
                now
        );
    }

    private AgentSummary skippedNewsInput(Candidate candidate, OffsetDateTime now) {
        return new AgentSummary(
                "News Source Input",
                "Neutral",
                5,
                "skipped",
                "News source lookup was skipped for this candidate to protect intraday scan speed.",
                List.of(
                        "Symbol: " + candidate.stock().symbol(),
                        "News source checks are capped by signals.news-max-source-checks / app.candidates.news.max-source-checks.",
                        "Catalyst will use live market behavior only for this candidate."
                ),
                List.of("No public news RSS lookup was performed for this candidate."),
                List.of(),
                now
        );
    }

    private int catalystScore(
            String action,
            double relativeVolume,
            double priceMovePercent,
            double gapPercent,
            boolean hasNews,
            boolean hasUnusualActivity,
            boolean hasSectorMomentum,
            AgentSummary news
    ) {
        int score = 4;
        if (hasNews) {
            score += 2;
        }
        if (hasUnusualActivity) {
            score += 1;
        }
        if (hasSectorMomentum) {
            score += 1;
        }
        if (relativeVolume >= 2.0) {
            score += 1;
        }
        if (Math.abs(priceMovePercent) >= 2.0 || Math.abs(gapPercent) >= 1.0) {
            score += 1;
        }
        if (isAligned(action, news)) {
            score += 2;
        }
        if (isConflicting(action, news)) {
            score -= 3;
        }
        if (isStale(news)) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    private String signal(String action, int score, AgentSummary news) {
        if (isConflicting(action, news)) {
            return "Conflicting Catalyst";
        }
        if (isAligned(action, news)) {
            if ("SELL".equalsIgnoreCase(action)) {
                return score >= 8 ? "Strong Bearish Catalyst" : "Bearish Catalyst";
            }
            if ("BUY".equalsIgnoreCase(action)) {
                return score >= 8 ? "Strong Bullish Catalyst" : "Bullish Catalyst";
            }
            return score >= 8 ? "Strong Directional Catalyst" : "Directional Catalyst";
        }
        if (score >= 9) {
            return "Strong News Catalyst";
        }
        if (score >= 7) {
            return "News Catalyst";
        }
        if (score >= 5) {
            return "Market-Driven Catalyst";
        }
        return "No Clear Catalyst";
    }

    private String sourceStatus(AgentSummary news, boolean hasNews) {
        if (news != null && isFreshSource(news.sourceStatus())) {
            return "source-backed";
        }
        if (isStale(news)) {
            return "stale-source";
        }
        if (hasNews) {
            return "candidate-source";
        }
        return "live-derived";
    }

    private List<String> evidence(
            Candidate candidate,
            IntradaySnapshot snapshot,
            double priceMovePercent,
            double gapPercent,
            AgentSummary news
    ) {
        List<String> evidence = new ArrayList<>();
        evidence.add("Candidate sources: " + candidate.sources());
        evidence.add("Candidate reasons: " + String.join("; ", candidate.reasons()));
        evidence.add("Relative volume: " + round(snapshot.relativeVolume()) + "x");
        evidence.add("Price move vs previous close: " + round(priceMovePercent) + "%");
        evidence.add("Opening gap vs previous close: " + round(gapPercent) + "%");
        if (news != null) {
            evidence.add("News input: " + news.signal() + " / " + news.score() + "/10 (" + news.sourceStatus() + ")");
            evidence.addAll(news.evidence());
        }
        return evidence;
    }

    private String summary(String signal, boolean hasNews, double relativeVolume, double priceMovePercent) {
        String sourceText = hasNews
                ? "news-backed candidate context is present"
                : "no verified news-backed event is attached";
        return signal + ": " + sourceText + ", relative volume is " + round(relativeVolume)
                + "x, and price move is " + round(priceMovePercent) + "%.";
    }

    private boolean isNegative(AgentSummary summary) {
        return summary != null && summary.signal() != null && summary.signal().toLowerCase().contains("negative");
    }

    private boolean isPositive(AgentSummary summary) {
        return summary != null && summary.signal() != null && summary.signal().toLowerCase().contains("positive");
    }

    private boolean isAligned(String action, AgentSummary news) {
        if ("BUY".equalsIgnoreCase(action)) {
            return isPositive(news);
        }
        if ("SELL".equalsIgnoreCase(action)) {
            return isNegative(news);
        }
        return false;
    }

    private boolean isConflicting(String action, AgentSummary news) {
        if ("BUY".equalsIgnoreCase(action)) {
            return isNegative(news);
        }
        if ("SELL".equalsIgnoreCase(action)) {
            return isPositive(news);
        }
        return false;
    }

    private boolean isStale(AgentSummary summary) {
        return summary != null && summary.sourceStatus() != null && summary.sourceStatus().toLowerCase().contains("stale");
    }

    private boolean isFreshSource(String sourceStatus) {
        return sourceStatus != null && "public-rss".equalsIgnoreCase(sourceStatus);
    }

    private List<String> sourceEvidence(String label, List<SourceItem> items, AiAgentAnalysis aiAnalysis) {
        List<String> evidence = new ArrayList<>();
        if (items != null) {
            items.stream()
                    .limit(3)
                    .map(item -> label + " source: " + item.sourceName() + ": " + item.title() + " (" + item.freshness() + ")")
                    .forEach(evidence::add);
        }
        if (aiAnalysis != null) {
            evidence.add("AI reasoning provider: " + aiReasoningService.providerName() + " / " + aiReasoningService.model());
            evidence.addAll(aiAnalysis.evidence());
        }
        return evidence;
    }

    private List<String> sourceWarnings(String sourceStatus, AiAgentAnalysis aiAnalysis) {
        if (aiAnalysis != null && !aiAnalysis.warnings().isEmpty()) {
            return aiAnalysis.warnings();
        }
        if (sourceStatus != null && sourceStatus.toLowerCase().contains("stale")) {
            return List.of("Only stale news context was collected; do not treat this as today's catalyst.");
        }
        if ("public-rss".equalsIgnoreCase(sourceStatus)) {
            return List.of("Public RSS news needs manual source-quality confirmation before trading.");
        }
        return List.of("News evidence needs price, volume, and QA confirmation before action.");
    }

    private List<SourceItem> sourceItems(AgentSummary news) {
        List<SourceItem> items = new ArrayList<>();
        if (news != null) {
            items.addAll(news.sourceItems());
        }
        return items;
    }

    private int newsScore(NewsSignalResponse signal) {
        if ("Positive".equalsIgnoreCase(signal.sentiment())) {
            return 8;
        }
        if ("Negative".equalsIgnoreCase(signal.sentiment())) {
            return 3;
        }
        if ("stale-public-rss".equalsIgnoreCase(signal.sourceStatus())) {
            return 4;
        }
        return "public-rss".equalsIgnoreCase(signal.sourceStatus()) ? 6 : 5;
    }

    private int clamp(int score) {
        return Math.max(0, Math.min(10, score));
    }

    private double percentMove(double current, double base) {
        if (base == 0) {
            return 0;
        }
        return ((current - base) / base) * 100;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
