package com.aiceo.ism.signals;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class OfficialAnnouncementService {
    private final OfficialAnnouncementRepository repository;
    private final RssFeedClient rssFeedClient;
    private final AppSettingsService appSettingsService;
    private final String announcementRssUrlTemplate;
    private final int freshnessHours;

    public OfficialAnnouncementService(
            OfficialAnnouncementRepository repository,
            RssFeedClient rssFeedClient,
            AppSettingsService appSettingsService,
            @Value("${app.signals.announcements-rss-url-template:}") String announcementRssUrlTemplate,
            @Value("${app.signals.announcements-freshness-hours:72}") int freshnessHours
    ) {
        this.repository = repository;
        this.rssFeedClient = rssFeedClient;
        this.appSettingsService = appSettingsService;
        this.announcementRssUrlTemplate = announcementRssUrlTemplate;
        this.freshnessHours = Math.max(1, freshnessHours);
    }

    public OfficialAnnouncement ingestManual(ManualAnnouncementRequest request) {
        OffsetDateTime now = OffsetDateTime.now();
        OfficialAnnouncement announcement = new OfficialAnnouncement(
                idFor(request.symbol(), request.sourceUrl(), request.title(), request.publishedAt()),
                normalize(request.symbol()),
                clean(request.title(), "Untitled announcement"),
                clean(request.sourceName(), "Official Announcement"),
                clean(request.sourceUrl(), ""),
                request.publishedAt() == null ? now : request.publishedAt(),
                clean(request.category(), "Announcement"),
                clean(request.summary(), request.title()),
                clean(request.sourceStatus(), "official-ingested"),
                SignalFreshness.fromPublishedAt(request.publishedAt() == null ? now : request.publishedAt(), now),
                now
        );
        repository.upsert(announcement);
        return announcement;
    }

    public List<OfficialAnnouncement> ingestConfiguredFeed(String symbol) {
        String normalizedSymbol = normalize(symbol);
        String template = appSettingsService.textValue("signals.announcements-rss-url-template", announcementRssUrlTemplate);
        if (template == null || template.isBlank()) {
            return List.of();
        }
        OffsetDateTime now = OffsetDateTime.now();
        String feedUrl = template.replace("{symbol}", normalizedSymbol);
        List<OfficialAnnouncement> announcements = rssFeedClient.fetch(feedUrl, 10).stream()
                .filter(item -> !item.sourceUrl().isBlank())
                .map(item -> new OfficialAnnouncement(
                        idFor(normalizedSymbol, item.sourceUrl(), item.title(), item.publishedAt()),
                        normalizedSymbol,
                        item.title(),
                        item.sourceName(),
                        item.sourceUrl(),
                        item.publishedAt(),
                        "Announcement",
                        item.summary().isBlank() ? item.title() : truncate(item.summary()),
                        "official-ingested",
                        SignalFreshness.fromPublishedAt(item.publishedAt(), now),
                        now
                ))
                .toList();
        announcements.forEach(repository::upsert);
        return announcements;
    }

    public List<OfficialAnnouncement> recent(String symbol, int limit) {
        return repository.findRecent(normalize(symbol), limit);
    }

    public List<OfficialAnnouncement> freshForSymbols(List<String> symbols) {
        int effectiveFreshnessHours = appSettingsService.intValue("signals.announcements-freshness-hours", freshnessHours);
        return repository.findFreshForSymbols(symbols.stream().map(this::normalize).distinct().toList(), effectiveFreshnessHours);
    }

    public void delete(String id) {
        repository.delete(id);
    }

    public List<SourceItem> sourceItems(String symbol) {
        return recent(symbol, 5).stream()
                .map(this::toSourceItem)
                .toList();
    }

    public SourceItem toSourceItem(OfficialAnnouncement announcement) {
        return new SourceItem(
                announcement.title(),
                announcement.sourceName(),
                announcement.sourceUrl(),
                announcement.publishedAt(),
                announcement.sourceStatus(),
                announcement.freshness(),
                announcement.summary()
        );
    }

    private String idFor(String symbol, String sourceUrl, String title, OffsetDateTime publishedAt) {
        String value = normalize(symbol) + "|" + clean(sourceUrl, "") + "|" + clean(title, "") + "|" + publishedAt;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable", exception);
        }
    }

    private String normalize(String symbol) {
        return symbol == null ? "" : symbol.trim().toUpperCase();
    }

    private String clean(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String truncate(String value) {
        return value.length() > 260 ? value.substring(0, 257) + "..." : value;
    }

    public record ManualAnnouncementRequest(
            String symbol,
            String title,
            String sourceName,
            String sourceUrl,
            OffsetDateTime publishedAt,
            String category,
            String summary,
            String sourceStatus
    ) {
    }
}
