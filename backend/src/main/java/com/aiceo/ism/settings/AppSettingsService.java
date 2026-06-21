package com.aiceo.ism.settings;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.aiceo.ism.auth.AuthException;

@Service
public class AppSettingsService {
    private final JdbcTemplate jdbcTemplate;
    private final Map<String, Definition> definitions;

    public AppSettingsService(
            JdbcTemplate jdbcTemplate,
            @Value("${app.candidates.default-limit:20}") int defaultResultLimit,
            @Value("${app.candidates.max-result-limit:500}") int maxResultLimit,
            @Value("${app.signals.announcements-freshness-hours:72}") int announcementFreshnessHours,
            @Value("${app.candidates.news.max-source-checks:8}") int newsMaxSourceChecks,
            @Value("${app.candidates.research.max-source-checks:8}") int researchMaxSourceChecks,
            @Value("${app.candidates.social.max-source-checks:5}") int socialMaxSourceChecks,
            @Value("${app.market-context.breadth-symbol-limit:50}") int breadthSymbolLimit,
            @Value("${app.ai.max-calls-per-scan:12}") int aiMaxCallsPerScan,
            @Value("${app.ai.max-symbols-per-scan:5}") int aiMaxSymbolsPerScan,
            @Value("${app.zerodha-stock-universe-limit:100}") int zerodhaStockUniverseLimit,
            @Value("${app.zerodha.max-concurrent-requests:1}") int zerodhaMaxConcurrentRequests,
            @Value("${app.zerodha.min-request-interval-ms:400}") int zerodhaMinRequestIntervalMs,
            @Value("${app.signals.news-rss-url-template:https://news.google.com/rss/search?q={query}&hl=en-IN&gl=IN&ceid=IN:en}") String newsRssUrlTemplate,
            @Value("${app.signals.news-rss-url-templates:}") String newsRssUrlTemplates,
            @Value("${app.signals.research-rss-url-template:}") String researchRssUrlTemplate,
            @Value("${app.signals.research-rss-url-templates:}") String researchRssUrlTemplates,
            @Value("${app.signals.social-rss-url-template:}") String socialRssUrlTemplate,
            @Value("${app.signals.announcements-rss-url-template:}") String announcementsRssUrlTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.definitions = definitions(
                defaultResultLimit,
                maxResultLimit,
                announcementFreshnessHours,
                newsMaxSourceChecks,
                researchMaxSourceChecks,
                socialMaxSourceChecks,
                breadthSymbolLimit,
                aiMaxCallsPerScan,
                aiMaxSymbolsPerScan,
                zerodhaStockUniverseLimit,
                zerodhaMaxConcurrentRequests,
                zerodhaMinRequestIntervalMs,
                newsRssUrlTemplate,
                newsRssUrlTemplates,
                researchRssUrlTemplate,
                researchRssUrlTemplates,
                socialRssUrlTemplate,
                announcementsRssUrlTemplate
        );
    }

    public List<AppSetting> list() {
        ensureDefaults();
        Map<String, StoredValue> values = storedValues();
        return definitions.values().stream()
                .sorted(Comparator.comparingInt(Definition::orderIndex))
                .map(definition -> toSetting(definition, values.get(definition.key())))
                .toList();
    }

    public int intValue(String key, int fallback) {
        Definition definition = definitions.get(key);
        if (definition == null) {
            return fallback;
        }
        ensureDefaults();
        return jdbcTemplate.query(
                "SELECT setting_value FROM app_settings WHERE setting_key = ?",
                (resultSet, rowNumber) -> {
                    try {
                        return Integer.parseInt(resultSet.getString("setting_value"));
                    } catch (NumberFormatException exception) {
                        return fallback;
                    }
                },
                key
        ).stream().findFirst().orElse(fallback);
    }

    public String textValue(String key, String fallback) {
        Definition definition = definitions.get(key);
        if (definition == null) {
            return fallback == null ? "" : fallback;
        }
        ensureDefaults();
        return jdbcTemplate.query(
                "SELECT setting_value FROM app_settings WHERE setting_key = ?",
                (resultSet, rowNumber) -> resultSet.getString("setting_value"),
                key
        ).stream().findFirst().orElse(definition.defaultValue());
    }

    public AppSetting update(String key, String value, UUID updatedBy) {
        Definition definition = definitions.get(key);
        if (definition == null) {
            throw new AuthException("Setting is not editable");
        }
        String normalizedValue = normalizeValue(definition, value);
        OffsetDateTime now = OffsetDateTime.now();
        int updated = jdbcTemplate.update("""
                UPDATE app_settings
                SET setting_value = ?, updated_by = ?, updated_at = ?
                WHERE setting_key = ?
                """,
                normalizedValue,
                updatedBy,
                now,
                key
        );
        if (updated == 0) {
            jdbcTemplate.update("""
                    INSERT INTO app_settings (setting_key, setting_value, updated_by, updated_at)
                    VALUES (?, ?, ?, ?)
                    """,
                    key,
                    normalizedValue,
                    updatedBy,
                    now
            );
        }
        return toSetting(definition, new StoredValue(normalizedValue, now));
    }

    private void ensureDefaults() {
        OffsetDateTime now = OffsetDateTime.now();
        for (Definition definition : definitions.values()) {
            Integer existing = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM app_settings WHERE setting_key = ?",
                    Integer.class,
                    definition.key()
            );
            if (existing != null && existing > 0) {
                continue;
            }
            jdbcTemplate.update("""
                    INSERT INTO app_settings (setting_key, setting_value, updated_by, updated_at)
                    VALUES (?, ?, ?, ?)
                    """,
                    definition.key(),
                    definition.defaultValue(),
                    null,
                    now
            );
        }
    }

    private Map<String, StoredValue> storedValues() {
        Map<String, StoredValue> values = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT setting_key, setting_value, updated_at FROM app_settings",
                resultSet -> {
                    values.put(
                            resultSet.getString("setting_key"),
                            new StoredValue(
                                    resultSet.getString("setting_value"),
                                    resultSet.getObject("updated_at", OffsetDateTime.class)
                            )
                    );
                }
        );
        return values;
    }

    private AppSetting toSetting(Definition definition, StoredValue storedValue) {
        String value = storedValue == null ? definition.defaultValue() : storedValue.value();
        OffsetDateTime updatedAt = storedValue == null ? OffsetDateTime.now() : storedValue.updatedAt();
        return new AppSetting(
                definition.key(),
                definition.label(),
                value,
                definition.valueType(),
                definition.description(),
                true,
                updatedAt
        );
    }

    private String normalizeValue(Definition definition, String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank() && definition.required()) {
            throw new AuthException("Setting value is required");
        }
        if (!definition.valueType().equals("integer")) {
            return normalized;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(normalized);
        } catch (NumberFormatException exception) {
            throw new AuthException("Setting value must be a number");
        }
        if (parsed < definition.min() || parsed > definition.max()) {
            throw new AuthException("Setting value must be between " + definition.min() + " and " + definition.max());
        }
        return String.valueOf(parsed);
    }

    private Map<String, Definition> definitions(
            int defaultResultLimit,
            int maxResultLimit,
            int announcementFreshnessHours,
            int newsMaxSourceChecks,
            int researchMaxSourceChecks,
            int socialMaxSourceChecks,
            int breadthSymbolLimit,
            int aiMaxCallsPerScan,
            int aiMaxSymbolsPerScan,
            int zerodhaStockUniverseLimit,
            int zerodhaMaxConcurrentRequests,
            int zerodhaMinRequestIntervalMs,
            String newsRssUrlTemplate,
            String newsRssUrlTemplates,
            String researchRssUrlTemplate,
            String researchRssUrlTemplates,
            String socialRssUrlTemplate,
            String announcementsRssUrlTemplate
    ) {
        Map<String, Definition> items = new LinkedHashMap<>();
        add(items, new Definition(
                "scanner.default-result-limit",
                "Default result limit",
                String.valueOf(defaultResultLimit),
                "integer",
                "Default number of opportunities when the user command does not include a count.",
                1,
                500,
                10
        ));
        add(items, new Definition(
                "scanner.max-result-limit",
                "Maximum result limit",
                String.valueOf(maxResultLimit),
                "integer",
                "Upper guardrail for very large user-requested result counts.",
                1,
                1000,
                20
        ));
        add(items, new Definition(
                "signals.announcements-freshness-hours",
                "Announcement freshness hours",
                String.valueOf(announcementFreshnessHours),
                "integer",
                "Freshness window used by official announcement evidence.",
                1,
                336,
                30
        ));
        add(items, new Definition(
                "signals.news-max-source-checks",
                "News source check cap",
                String.valueOf(newsMaxSourceChecks),
                "integer",
                "Maximum candidate symbols checked by the public news collector.",
                0,
                100,
                35
        ));
        add(items, new Definition(
                "signals.research-max-source-checks",
                "Research source check cap",
                String.valueOf(researchMaxSourceChecks),
                "integer",
                "Maximum candidate symbols checked by the research/announcement collector.",
                0,
                100,
                38
        ));
        add(items, new Definition(
                "signals.social-max-source-checks",
                "Social source check cap",
                String.valueOf(socialMaxSourceChecks),
                "integer",
                "Maximum candidate symbols checked by the approved public social source collector.",
                0,
                100,
                40
        ));
        add(items, new Definition(
                "market.breadth-symbol-limit",
                "Market breadth symbol limit",
                String.valueOf(breadthSymbolLimit),
                "integer",
                "Number of liquid stocks sampled for market breadth and sector intelligence.",
                10,
                500,
                50
        ));
        add(items, new Definition(
                "ai.max-calls-per-scan",
                "AI calls per scan",
                String.valueOf(aiMaxCallsPerScan),
                "integer",
                "Maximum AI calls allowed during one scan before deterministic fallback is used.",
                0,
                200,
                60
        ));
        add(items, new Definition(
                "ai.max-symbols-per-scan",
                "AI symbols per scan",
                String.valueOf(aiMaxSymbolsPerScan),
                "integer",
                "Maximum unique stock symbols that can receive AI reasoning during one scan. Larger scans use deterministic fallback for the rest.",
                0,
                100,
                70
        ));
        add(items, new Definition(
                "zerodha.max-concurrent-requests",
                "Zerodha concurrent requests",
                String.valueOf(zerodhaMaxConcurrentRequests),
                "integer",
                "Maximum live Zerodha requests allowed at the same time. Keep conservative unless you confirm Kite rate limits.",
                1,
                3,
                80
        ));
        add(items, new Definition(
                "zerodha.stock-universe-limit",
                "Zerodha stock universe limit",
                String.valueOf(zerodhaStockUniverseLimit),
                "integer",
                "Maximum NSE stocks loaded into one live scan universe before candidate filtering.",
                20,
                1000,
                85
        ));
        add(items, new Definition(
                "zerodha.min-request-interval-ms",
                "Zerodha request spacing ms",
                String.valueOf(zerodhaMinRequestIntervalMs),
                "integer",
                "Minimum delay between Zerodha API calls during live scans.",
                100,
                2000,
                90
        ));
        add(items, new Definition(
                "signals.news-rss-url-template",
                "News RSS template",
                clean(newsRssUrlTemplate),
                "text",
                "Primary public news RSS template. Supported tokens: {query}, {symbol}, {company}.",
                0,
                0,
                100,
                false
        ));
        add(items, new Definition(
                "signals.news-rss-url-templates",
                "Extra news RSS templates",
                clean(newsRssUrlTemplates),
                "text",
                "Optional comma-separated extra public news RSS templates.",
                0,
                0,
                110,
                false
        ));
        add(items, new Definition(
                "signals.research-rss-url-template",
                "Research RSS template",
                clean(researchRssUrlTemplate),
                "text",
                "Optional public research or announcement RSS template. Supported tokens: {query}, {symbol}, {company}.",
                0,
                0,
                120,
                false
        ));
        add(items, new Definition(
                "signals.research-rss-url-templates",
                "Extra research RSS templates",
                clean(researchRssUrlTemplates),
                "text",
                "Optional comma-separated extra public research or exchange announcement RSS templates.",
                0,
                0,
                130,
                false
        ));
        add(items, new Definition(
                "signals.social-rss-url-template",
                "Social RSS template",
                clean(socialRssUrlTemplate),
                "text",
                "Optional approved public social/RSS template for social sentiment evidence.",
                0,
                0,
                140,
                false
        ));
        add(items, new Definition(
                "signals.announcements-rss-url-template",
                "Announcement RSS template",
                clean(announcementsRssUrlTemplate),
                "text",
                "Optional approved official announcement RSS template for scheduled ingestion.",
                0,
                0,
                150,
                false
        ));
        return items;
    }

    private void add(Map<String, Definition> items, Definition definition) {
        items.put(definition.key(), definition);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record Definition(
            String key,
            String label,
            String defaultValue,
            String valueType,
            String description,
            int min,
            int max,
            int orderIndex,
            boolean required
    ) {
        Definition(
                String key,
                String label,
                String defaultValue,
                String valueType,
                String description,
                int min,
                int max,
                int orderIndex
        ) {
            this(key, label, defaultValue, valueType, description, min, max, orderIndex, true);
        }
    }

    private record StoredValue(String value, OffsetDateTime updatedAt) {
    }
}
