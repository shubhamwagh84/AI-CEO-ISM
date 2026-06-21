package com.aiceo.ism.signals;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class NewsSignalService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final RssFeedClient rssFeedClient;
    private final AppSettingsService appSettingsService;
    private final String newsFeedUrlTemplate;
    private final String newsFeedUrlTemplates;
    private final ConcurrentMap<String, CachedNewsSignal> cache = new ConcurrentHashMap<>();

    public NewsSignalService(
            RssFeedClient rssFeedClient,
            AppSettingsService appSettingsService,
            @Value("${app.signals.news-rss-url-template:https://news.google.com/rss/search?q={query}&hl=en-IN&gl=IN&ceid=IN:en}") String newsFeedUrlTemplate,
            @Value("${app.signals.news-rss-url-templates:}") String newsFeedUrlTemplates
    ) {
        this.rssFeedClient = rssFeedClient;
        this.appSettingsService = appSettingsService;
        this.newsFeedUrlTemplate = newsFeedUrlTemplate;
        this.newsFeedUrlTemplates = newsFeedUrlTemplates;
    }

    public NewsSignalResponse signal(String symbol) {
        return signal(symbol, "");
    }

    public NewsSignalResponse signal(String symbol, String companyName) {
        String normalizedSymbol = normalize(symbol);
        OffsetDateTime now = OffsetDateTime.now();
        CachedNewsSignal cached = cache.get(normalizedSymbol);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.response();
        }
        List<SourceItem> items = feedUrls(normalizedSymbol, companyName).stream()
                .flatMap(feedUrl -> rssFeedClient.fetch(feedUrl, 5).stream())
                .filter(item -> !item.sourceUrl().isBlank())
                .filter(item -> isRelevant(item, normalizedSymbol, companyName))
                .map(item -> new SourceItem(
                        item.title(),
                        item.sourceName(),
                        item.sourceUrl(),
                        item.publishedAt(),
                        "public-rss",
                        SignalFreshness.fromPublishedAt(item.publishedAt(), now),
                        summary(item.summary(), item.title())
                ))
                .distinct()
                .limit(8)
                .toList();

        if (items.isEmpty()) {
            return cache(normalizedSymbol, unavailableSignal(normalizedSymbol, now), now);
        }
        boolean hasTradableFreshness = items.stream().anyMatch(this::tradableFreshness);
        String sourceStatus = hasTradableFreshness ? "public-rss" : "stale-public-rss";

        return cache(normalizedSymbol, new NewsSignalResponse(
                normalizedSymbol,
                sourceStatus,
                sentiment(items),
                summaryFor(items),
                SignalFreshness.aggregate(items),
                now,
                items
        ), now);
    }

    private boolean tradableFreshness(SourceItem item) {
        return "fresh".equalsIgnoreCase(item.freshness()) || "recent".equalsIgnoreCase(item.freshness());
    }

    private List<String> feedUrls(String symbol, String companyName) {
        Set<String> templates = new LinkedHashSet<>();
        String primaryTemplate = appSettingsService.textValue("signals.news-rss-url-template", newsFeedUrlTemplate);
        String extraTemplates = appSettingsService.textValue("signals.news-rss-url-templates", newsFeedUrlTemplates);
        if (primaryTemplate != null && !primaryTemplate.isBlank()) {
            templates.add(primaryTemplate);
        }
        if (extraTemplates != null && !extraTemplates.isBlank()) {
            for (String template : extraTemplates.split(",")) {
                if (!template.isBlank()) {
                    templates.add(template.trim());
                }
            }
        }
        if (templates.isEmpty()) {
            return List.of();
        }
        List<String> queries = new ArrayList<>();
        queries.add(symbol + " NSE stock");
        if (companyName != null && !companyName.isBlank()) {
            queries.add(companyName + " NSE stock");
        }
        return templates.stream()
                .flatMap(template -> queries.stream().map(query -> expandTemplate(template, symbol, companyName, query)))
                .distinct()
                .toList();
    }

    private String expandTemplate(String template, String symbol, String companyName, String query) {
        return template
                .replace("{query}", URLEncoder.encode(query, StandardCharsets.UTF_8))
                .replace("{symbol}", URLEncoder.encode(symbol, StandardCharsets.UTF_8))
                .replace("{company}", URLEncoder.encode(companyName == null ? "" : companyName, StandardCharsets.UTF_8));
    }

    private boolean isRelevant(RssSourceItem item, String symbol, String companyName) {
        String text = (item.title() + " " + item.summary() + " " + item.sourceName()).toLowerCase();
        String normalized = symbol.toLowerCase();
        String company = companyName == null ? "" : companyName.toLowerCase();
        return text.contains(normalized)
                || text.contains(normalized.replace("-", " "))
                || (!company.isBlank() && text.contains(company));
    }

    private String summaryFor(List<SourceItem> items) {
        long staleCount = items.stream().filter(item -> "stale".equalsIgnoreCase(item.freshness())).count();
        long freshOrRecent = items.size() - staleCount;
        if (freshOrRecent == 0) {
            return "Public RSS returned only stale symbol-matched news. Treat as background context, not an intraday catalyst.";
        }
        if (staleCount > 0) {
            return "Public RSS returned " + freshOrRecent + " fresh/recent item(s) and " + staleCount + " stale item(s). Confirm source quality before trading.";
        }
        return "Public RSS returned " + items.size() + " fresh/recent symbol-matched source item(s). Confirm source quality before trading.";
    }

    private String sentiment(List<SourceItem> items) {
        int score = 0;
        for (SourceItem item : items) {
            String text = (item.title() + " " + item.summary()).toLowerCase();
            if (text.matches(".*\\b(gain|gains|rises|surges|wins|order|profit|beats|upgrade|positive|growth)\\b.*")) {
                score++;
            }
            if (text.matches(".*\\b(fall|falls|drops|loss|probe|penalty|downgrade|negative|weak|misses)\\b.*")) {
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

    private String summary(String summary, String title) {
        String value = summary == null || summary.isBlank() ? title : summary;
        return value.length() > 260 ? value.substring(0, 257) + "..." : value;
    }

    private NewsSignalResponse unavailableSignal(String symbol, OffsetDateTime now) {
        return new NewsSignalResponse(
                symbol,
                "unavailable",
                "Neutral",
                "No symbol-matched public RSS news was collected for this stock.",
                "unavailable",
                now,
                List.of()
        );
    }

    private String normalize(String symbol) {
        return symbol == null ? "" : symbol.trim().toUpperCase();
    }

    private NewsSignalResponse cache(String symbol, NewsSignalResponse response, OffsetDateTime now) {
        cache.put(symbol, new CachedNewsSignal(response, now.plus(CACHE_TTL)));
        return response;
    }

    private record CachedNewsSignal(NewsSignalResponse response, OffsetDateTime expiresAt) {
    }
}
