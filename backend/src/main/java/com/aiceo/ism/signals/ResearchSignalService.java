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
public class ResearchSignalService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final RssFeedClient rssFeedClient;
    private final OfficialAnnouncementService announcementService;
    private final AppSettingsService appSettingsService;
    private final String researchFeedUrlTemplate;
    private final String researchFeedUrlTemplates;
    private final ConcurrentMap<String, CachedResearchSignal> cache = new ConcurrentHashMap<>();

    public ResearchSignalService(
            RssFeedClient rssFeedClient,
            OfficialAnnouncementService announcementService,
            AppSettingsService appSettingsService,
            @Value("${app.signals.research-rss-url-template:}") String researchFeedUrlTemplate,
            @Value("${app.signals.research-rss-url-templates:}") String researchFeedUrlTemplates
    ) {
        this.rssFeedClient = rssFeedClient;
        this.announcementService = announcementService;
        this.appSettingsService = appSettingsService;
        this.researchFeedUrlTemplate = researchFeedUrlTemplate;
        this.researchFeedUrlTemplates = researchFeedUrlTemplates;
    }

    public ResearchSignalResponse signal(String symbol) {
        return signal(symbol, "");
    }

    public ResearchSignalResponse signal(String symbol, String companyName) {
        String normalizedSymbol = normalize(symbol);
        OffsetDateTime now = OffsetDateTime.now();
        CachedResearchSignal cached = cache.get(normalizedSymbol);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.response();
        }
        List<SourceItem> items = new ArrayList<>(announcementService.sourceItems(normalizedSymbol));
        items.addAll(configuredFeedItems(normalizedSymbol, companyName, now));
        items.addAll(officialVerificationLinks(normalizedSymbol, now));

        boolean hasTradableFreshness = items.stream().anyMatch(this::tradableFreshness);
        String sourceStatus = items.stream().anyMatch(item -> "official-ingested".equalsIgnoreCase(item.sourceStatus()) && tradableFreshness(item))
                ? "official-ingested"
                : items.stream().anyMatch(item -> "public-rss".equalsIgnoreCase(item.sourceStatus()) && tradableFreshness(item))
                ? "public-rss"
                : items.stream().anyMatch(item -> "public-rss".equalsIgnoreCase(item.sourceStatus()) || "official-ingested".equalsIgnoreCase(item.sourceStatus()))
                ? (hasTradableFreshness ? "public-rss" : "stale-public-rss")
                : "official-link";

        return cache(normalizedSymbol, new ResearchSignalResponse(
                normalizedSymbol,
                sourceStatus,
                researchBias(items),
                summaryFor(sourceStatus, items),
                SignalFreshness.aggregate(items),
                now,
                items
        ), now);
    }

    private boolean tradableFreshness(SourceItem item) {
        return "fresh".equalsIgnoreCase(item.freshness()) || "recent".equalsIgnoreCase(item.freshness());
    }

    private List<SourceItem> configuredFeedItems(String symbol, String companyName, OffsetDateTime now) {
        List<String> urls = feedUrls(symbol, companyName);
        if (urls.isEmpty()) {
            return List.of();
        }
        return urls.stream()
                .flatMap(feedUrl -> rssFeedClient.fetch(feedUrl, 5).stream())
                .filter(item -> !item.sourceUrl().isBlank())
                .filter(item -> isRelevant(item, symbol, companyName))
                .map(item -> new SourceItem(
                        item.title(),
                        item.sourceName(),
                        item.sourceUrl(),
                        item.publishedAt(),
                        "public-rss",
                        SignalFreshness.fromPublishedAt(item.publishedAt(), now),
                        truncate(item.summary().isBlank() ? item.title() : item.summary())
                ))
                .distinct()
                .limit(8)
                .toList();
    }

    private List<String> feedUrls(String symbol, String companyName) {
        Set<String> templates = new LinkedHashSet<>();
        String primaryTemplate = appSettingsService.textValue("signals.research-rss-url-template", researchFeedUrlTemplate);
        String extraTemplates = appSettingsService.textValue("signals.research-rss-url-templates", researchFeedUrlTemplates);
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
        queries.add(symbol + " announcement results order");
        if (companyName != null && !companyName.isBlank()) {
            queries.add(companyName + " announcement results order");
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

    private List<SourceItem> officialVerificationLinks(String symbol, OffsetDateTime now) {
        String encoded = URLEncoder.encode(symbol, StandardCharsets.UTF_8);
        return List.of(
                new SourceItem(
                        "NSE corporate announcements lookup for " + symbol,
                        "NSE Corporate Filings",
                        "https://www.nseindia.com/companies-listing/corporate-filings-announcements",
                        now,
                        "official-link",
                        "verification-needed",
                        "Open this official NSE page and verify latest announcements for " + symbol + " before relying on a catalyst."
                ),
                new SourceItem(
                        "BSE announcements search for " + symbol,
                        "BSE Corporate Announcements",
                        "https://www.bseindia.com/corporates/ann.html?scrip=" + encoded,
                        now,
                        "official-link",
                        "verification-needed",
                        "Open this official BSE page and verify filings, results, board updates, or corporate actions for " + symbol + "."
                )
        );
    }

    private String researchBias(List<SourceItem> items) {
        int score = 0;
        for (SourceItem item : items) {
            String text = (item.title() + " " + item.summary()).toLowerCase();
            if (text.matches(".*\\b(order|contract|approval|result|profit|dividend|expansion|upgrade|merger|acquisition)\\b.*")) {
                score++;
            }
            if (text.matches(".*\\b(loss|penalty|default|downgrade|resignation|delay|investigation|pledge)\\b.*")) {
                score--;
            }
        }
        if (score > 0) {
            return "Positive";
        }
        if (score < 0) {
            return "Negative";
        }
        return "Verification Needed";
    }

    private String summaryFor(String sourceStatus, List<SourceItem> items) {
        long ingestedCount = items.stream()
                .filter(item -> "official-ingested".equalsIgnoreCase(item.sourceStatus()))
                .count();
        long staleCount = items.stream()
                .filter(item -> "stale".equalsIgnoreCase(item.freshness()))
                .count();
        if (ingestedCount > 0) {
            if (staleCount > 0) {
                return "Stored official announcement evidence found: " + ingestedCount + " item(s), including " + staleCount + " stale item(s). Prefer fresh/recent evidence for intraday action.";
            }
            return "Stored official announcement evidence found: " + ingestedCount + " fresh/recent item(s).";
        }
        if ("public-rss".equalsIgnoreCase(sourceStatus)) {
            if (staleCount > 0) {
                return "Configured research RSS returned source item(s), but stale evidence is present. Confirm latest exchange/company filings before trading.";
            }
            return "Configured research RSS returned fresh/recent source item(s). Confirm source quality before trading.";
        }
        return "Only official verification links are available. No collected announcement evidence is available yet, so this should not promote an intraday catalyst by itself.";
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > 260 ? value.substring(0, 257) + "..." : value;
    }

    private String normalize(String symbol) {
        return symbol == null ? "" : symbol.trim().toUpperCase();
    }

    private ResearchSignalResponse cache(String symbol, ResearchSignalResponse response, OffsetDateTime now) {
        cache.put(symbol, new CachedResearchSignal(response, now.plus(CACHE_TTL)));
        return response;
    }

    private record CachedResearchSignal(ResearchSignalResponse response, OffsetDateTime expiresAt) {
    }
}
