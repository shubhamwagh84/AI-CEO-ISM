package com.aiceo.ism.signals;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class SocialSignalService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final RssFeedClient rssFeedClient;
    private final AppSettingsService appSettingsService;
    private final String socialRssUrlTemplate;
    private final ConcurrentMap<String, CachedSocialSignal> cache = new ConcurrentHashMap<>();

    public SocialSignalService(
            RssFeedClient rssFeedClient,
            AppSettingsService appSettingsService,
            @Value("${app.signals.social-rss-url-template:}") String socialRssUrlTemplate
    ) {
        this.rssFeedClient = rssFeedClient;
        this.appSettingsService = appSettingsService;
        this.socialRssUrlTemplate = socialRssUrlTemplate == null ? "" : socialRssUrlTemplate.trim();
    }

    public SocialSignalResponse signal(String symbol) {
        String normalizedSymbol = normalize(symbol);
        OffsetDateTime now = OffsetDateTime.now();
        CachedSocialSignal cached = cache.get(normalizedSymbol);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.response();
        }
        String template = template();
        if (template.isBlank()) {
            return cache(normalizedSymbol, unavailable(normalizedSymbol, now), now);
        }

        List<SourceItem> items = rssFeedClient.fetch(feedUrl(template, normalizedSymbol), 5).stream()
                .filter(item -> !item.sourceUrl().isBlank())
                .filter(item -> isRelevant(item, normalizedSymbol))
                .map(item -> new SourceItem(
                        item.title(),
                        item.sourceName(),
                        item.sourceUrl(),
                        item.publishedAt(),
                        "public-social",
                        SignalFreshness.fromPublishedAt(item.publishedAt(), now),
                        truncate(item.summary().isBlank() ? item.title() : item.summary())
                ))
                .toList();

        if (items.isEmpty()) {
            return cache(normalizedSymbol, unavailable(normalizedSymbol, now), now);
        }

        String sentiment = sentiment(items);
        boolean hasTradableFreshness = items.stream().anyMatch(this::tradableFreshness);
        return cache(normalizedSymbol, new SocialSignalResponse(
                normalizedSymbol,
                hasTradableFreshness ? "public-social" : "stale-public-social",
                sentiment,
                items.size() >= 3 ? "High" : "Medium",
                true,
                "Approved social source returned " + items.size() + " symbol-matched item(s). This remains caution-weighted.",
                SignalFreshness.aggregate(items),
                now,
                items
        ), now);
    }

    private boolean tradableFreshness(SourceItem item) {
        return "fresh".equalsIgnoreCase(item.freshness()) || "recent".equalsIgnoreCase(item.freshness());
    }

    private SocialSignalResponse unavailable(String symbol, OffsetDateTime now) {
        return new SocialSignalResponse(
                symbol,
                "unavailable",
                "Neutral",
                "Unavailable",
                true,
                "No approved social sentiment source is configured. Social signal is excluded from candidate promotion.",
                "verification-needed",
                now,
                List.of()
        );
    }

    private String template() {
        return appSettingsService.textValue("signals.social-rss-url-template", socialRssUrlTemplate).trim();
    }

    private String feedUrl(String template, String symbol) {
        String query = URLEncoder.encode(symbol + " stock sentiment", StandardCharsets.UTF_8);
        return template.replace("{query}", query).replace("{symbol}", symbol);
    }

    private boolean isRelevant(RssSourceItem item, String symbol) {
        String text = (item.title() + " " + item.summary() + " " + item.sourceName()).toLowerCase();
        return text.contains(symbol.toLowerCase());
    }

    private String sentiment(List<SourceItem> items) {
        int score = 0;
        for (SourceItem item : items) {
            String text = (item.title() + " " + item.summary()).toLowerCase();
            if (text.matches(".*\\b(bullish|breakout|surge|positive|buying|momentum|buzz)\\b.*")) {
                score++;
            }
            if (text.matches(".*\\b(bearish|fall|panic|selloff|negative|fraud|probe)\\b.*")) {
                score--;
            }
        }
        if (score > 0) {
            return "Positive";
        }
        if (score < 0) {
            return "Negative";
        }
        return "Neutral";
    }

    private String truncate(String value) {
        return value == null || value.length() <= 260 ? value : value.substring(0, 257) + "...";
    }

    private String normalize(String symbol) {
        return symbol == null ? "" : symbol.trim().toUpperCase();
    }

    private SocialSignalResponse cache(String symbol, SocialSignalResponse response, OffsetDateTime now) {
        cache.put(symbol, new CachedSocialSignal(response, now.plus(CACHE_TTL)));
        return response;
    }

    private record CachedSocialSignal(SocialSignalResponse response, OffsetDateTime expiresAt) {
    }
}
