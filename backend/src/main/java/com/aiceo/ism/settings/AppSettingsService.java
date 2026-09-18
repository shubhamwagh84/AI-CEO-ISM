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
            @Value("${app.ai.max-calls-per-scan:30}") int aiMaxCallsPerScan,
            @Value("${app.ai.max-symbols-per-scan:5}") int aiMaxSymbolsPerScan,
            @Value("${app.scan.stock-universe-limit:200}") int scanStockUniverseLimit,
            @Value("${app.scan.full-analysis-parallelism:4}") int scanFullAnalysisParallelism,
            @Value("${app.scan.index-universe.enabled:true}") boolean scanIndexUniverseEnabled,
            @Value("${app.scan.index-universe.nifty50-url:https://archives.nseindia.com/content/indices/ind_nifty50list.csv}") String scanNifty50Url,
            @Value("${app.scan.index-universe.nifty100-url:https://archives.nseindia.com/content/indices/ind_nifty100list.csv}") String scanNifty100Url,
            @Value("${app.scan.index-universe.nifty200-url:https://archives.nseindia.com/content/indices/ind_nifty200list.csv}") String scanNifty200Url,
            @Value("${app.scan.index-universe.nifty500-url:https://archives.nseindia.com/content/indices/ind_nifty500list.csv}") String scanNifty500Url,
            @Value("${app.scan.index-universe.http-timeout-seconds:20}") int scanIndexUniverseTimeoutSeconds,
            @Value("${app.zerodha-stock-universe-limit:100}") int zerodhaStockUniverseLimit,
            @Value("${app.zerodha.max-concurrent-requests:1}") int zerodhaMaxConcurrentRequests,
            @Value("${app.zerodha.min-request-interval-ms:400}") int zerodhaMinRequestIntervalMs,
            @Value("${app.positions.review-parallelism:3}") int positionReviewParallelism,
            @Value("${app.signals.news-rss-url-template:https://news.google.com/rss/search?q={query}&hl=en-IN&gl=IN&ceid=IN:en}") String newsRssUrlTemplate,
            @Value("${app.signals.news-rss-url-templates:}") String newsRssUrlTemplates,
            @Value("${app.signals.research-rss-url-template:}") String researchRssUrlTemplate,
            @Value("${app.signals.research-rss-url-templates:}") String researchRssUrlTemplates,
            @Value("${app.signals.social-rss-url-template:}") String socialRssUrlTemplate,
            @Value("${app.signals.announcements-rss-url-template:}") String announcementsRssUrlTemplate,
            @Value("${app.signals.announcements-rss-url-templates:}") String announcementsRssUrlTemplates,
            @Value("${app.signals.announcements-ingestion.enabled:false}") boolean announcementIngestionEnabled,
            @Value("${app.signals.announcements-ingestion.fixed-delay-minutes:30}") int announcementIngestionDelayMinutes,
            @Value("${app.signals.announcements-ingestion.symbols:}") String announcementIngestionSymbols,
            @Value("${app.signals.institutional.fii-dii-url:}") String institutionalFiiDiiUrl,
            @Value("${app.signals.institutional.bulk-block-deals-url:}") String institutionalBulkBlockDealsUrl,
            @Value("${app.signals.institutional.large-deals-url:}") String institutionalLargeDealsUrl,
            @Value("${app.signals.institutional.manual.fii-net-value-crore:}") String institutionalFiiNetValueCrore,
            @Value("${app.signals.institutional.manual.dii-net-value-crore:}") String institutionalDiiNetValueCrore,
            @Value("${app.signals.institutional.manual.bulk-deal-symbols:}") String institutionalBulkDealSymbols,
            @Value("${app.signals.institutional.manual.block-deal-symbols:}") String institutionalBlockDealSymbols,
            @Value("${app.signals.institutional.manual.delivery-percent-by-symbol:}") String institutionalDeliveryPercentBySymbol,
            @Value("${app.signals.institutional.manual.oi-change-percent-by-symbol:}") String institutionalOiChangePercentBySymbol,
            @Value("${app.signals.institutional.manual.long-buildup-symbols:}") String institutionalLongBuildupSymbols,
            @Value("${app.signals.institutional.manual.short-buildup-symbols:}") String institutionalShortBuildupSymbols,
            @Value("${app.signals.institutional.manual.short-covering-symbols:}") String institutionalShortCoveringSymbols,
            @Value("${app.signals.institutional.manual.long-unwinding-symbols:}") String institutionalLongUnwindingSymbols,
            @Value("${app.signals.institutional.automated-data-url-template:}") String institutionalAutomatedDataUrlTemplate,
            @Value("${app.signals.options.automated-data-url-template:}") String optionsAutomatedDataUrlTemplate,
            @Value("${app.signals.options.fno-symbols:}") String optionsFnoSymbols,
            @Value("${app.signals.options.manual.pcr-by-symbol:}") String optionsPcrBySymbol,
            @Value("${app.signals.options.manual.max-pain-by-symbol:}") String optionsMaxPainBySymbol,
            @Value("${app.signals.options.manual.call-writing-strike-by-symbol:}") String optionsCallWritingBySymbol,
            @Value("${app.signals.options.manual.put-writing-strike-by-symbol:}") String optionsPutWritingBySymbol,
            @Value("${app.signals.options.manual.support-strike-by-symbol:}") String optionsSupportBySymbol,
            @Value("${app.signals.options.manual.resistance-strike-by-symbol:}") String optionsResistanceBySymbol,
            @Value("${app.signals.options.manual.call-oi-change-percent-by-symbol:}") String optionsCallOiChangeBySymbol,
            @Value("${app.signals.options.manual.put-oi-change-percent-by-symbol:}") String optionsPutOiChangeBySymbol,
            @Value("${app.signals.options.manual.unusual-activity-symbols:}") String optionsUnusualActivitySymbols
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
                scanStockUniverseLimit,
                scanFullAnalysisParallelism,
                scanIndexUniverseEnabled,
                scanNifty50Url,
                scanNifty100Url,
                scanNifty200Url,
                scanNifty500Url,
                scanIndexUniverseTimeoutSeconds,
                zerodhaStockUniverseLimit,
                zerodhaMaxConcurrentRequests,
                zerodhaMinRequestIntervalMs,
                positionReviewParallelism,
                newsRssUrlTemplate,
                newsRssUrlTemplates,
                researchRssUrlTemplate,
                researchRssUrlTemplates,
                socialRssUrlTemplate,
                announcementsRssUrlTemplate,
                announcementsRssUrlTemplates,
                announcementIngestionEnabled,
                announcementIngestionDelayMinutes,
                announcementIngestionSymbols,
                institutionalFiiDiiUrl,
                institutionalBulkBlockDealsUrl,
                institutionalLargeDealsUrl,
                institutionalFiiNetValueCrore,
                institutionalDiiNetValueCrore,
                institutionalBulkDealSymbols,
                institutionalBlockDealSymbols,
                institutionalDeliveryPercentBySymbol,
                institutionalOiChangePercentBySymbol,
                institutionalLongBuildupSymbols,
                institutionalShortBuildupSymbols,
                institutionalShortCoveringSymbols,
                institutionalLongUnwindingSymbols,
                institutionalAutomatedDataUrlTemplate,
                optionsAutomatedDataUrlTemplate,
                optionsFnoSymbols,
                optionsPcrBySymbol,
                optionsMaxPainBySymbol,
                optionsCallWritingBySymbol,
                optionsPutWritingBySymbol,
                optionsSupportBySymbol,
                optionsResistanceBySymbol,
                optionsCallOiChangeBySymbol,
                optionsPutOiChangeBySymbol,
                optionsUnusualActivitySymbols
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
            int scanStockUniverseLimit,
            int scanFullAnalysisParallelism,
            boolean scanIndexUniverseEnabled,
            String scanNifty50Url,
            String scanNifty100Url,
            String scanNifty200Url,
            String scanNifty500Url,
            int scanIndexUniverseTimeoutSeconds,
            int zerodhaStockUniverseLimit,
            int zerodhaMaxConcurrentRequests,
            int zerodhaMinRequestIntervalMs,
            int positionReviewParallelism,
            String newsRssUrlTemplate,
            String newsRssUrlTemplates,
            String researchRssUrlTemplate,
            String researchRssUrlTemplates,
            String socialRssUrlTemplate,
            String announcementsRssUrlTemplate,
            String announcementsRssUrlTemplates,
            boolean announcementIngestionEnabled,
            int announcementIngestionDelayMinutes,
            String announcementIngestionSymbols,
            String institutionalFiiDiiUrl,
            String institutionalBulkBlockDealsUrl,
            String institutionalLargeDealsUrl,
            String institutionalFiiNetValueCrore,
            String institutionalDiiNetValueCrore,
            String institutionalBulkDealSymbols,
            String institutionalBlockDealSymbols,
            String institutionalDeliveryPercentBySymbol,
            String institutionalOiChangePercentBySymbol,
            String institutionalLongBuildupSymbols,
            String institutionalShortBuildupSymbols,
            String institutionalShortCoveringSymbols,
            String institutionalLongUnwindingSymbols,
            String institutionalAutomatedDataUrlTemplate,
            String optionsAutomatedDataUrlTemplate,
            String optionsFnoSymbols,
            String optionsPcrBySymbol,
            String optionsMaxPainBySymbol,
            String optionsCallWritingBySymbol,
            String optionsPutWritingBySymbol,
            String optionsSupportBySymbol,
            String optionsResistanceBySymbol,
            String optionsCallOiChangeBySymbol,
            String optionsPutOiChangeBySymbol,
            String optionsUnusualActivitySymbols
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
                "scanner.stock-universe-limit",
                "Scan stock universe limit",
                String.valueOf(scanStockUniverseLimit),
                "integer",
                "Official Nifty universe size requested before final top-N ranking. Use 50, 100, 200, or 500 based on speed and coverage needs.",
                20,
                500,
                75
        ));
        add(items, new Definition(
                "scanner.full-analysis-parallelism",
                "Full-analysis workers",
                String.valueOf(Math.max(1, scanFullAnalysisParallelism)),
                "integer",
                "Maximum shortlisted stocks analyzed at the same time. Keep this conservative to respect broker API limits.",
                1,
                8,
                76
        ));
        add(items, new Definition(
                "scanner.index-universe.enabled",
                "Official Nifty universe enabled",
                String.valueOf(scanIndexUniverseEnabled),
                "text",
                "When true, scans start from official Nifty 50/100/200/500 constituent CSVs before Zerodha live scoring.",
                0,
                0,
                77,
                true
        ));
        add(items, new Definition(
                "scanner.index-universe.nifty50-url",
                "Nifty 50 official CSV URL",
                clean(scanNifty50Url),
                "text",
                "Official constituent CSV used when scan stock universe limit is 50 or below.",
                0,
                0,
                78,
                true
        ));
        add(items, new Definition(
                "scanner.index-universe.nifty100-url",
                "Nifty 100 official CSV URL",
                clean(scanNifty100Url),
                "text",
                "Official constituent CSV used when scan stock universe limit is above 50 and up to 100.",
                0,
                0,
                79,
                true
        ));
        add(items, new Definition(
                "scanner.index-universe.nifty200-url",
                "Nifty 200 official CSV URL",
                clean(scanNifty200Url),
                "text",
                "Official constituent CSV used when scan stock universe limit is above 100 and up to 200.",
                0,
                0,
                80,
                true
        ));
        add(items, new Definition(
                "scanner.index-universe.nifty500-url",
                "Nifty 500 official CSV URL",
                clean(scanNifty500Url),
                "text",
                "Official constituent CSV used when scan stock universe limit is above 200.",
                0,
                0,
                81,
                true
        ));
        add(items, new Definition(
                "scanner.index-universe.http-timeout-seconds",
                "Nifty CSV timeout seconds",
                String.valueOf(scanIndexUniverseTimeoutSeconds),
                "integer",
                "HTTP timeout for loading official Nifty constituent CSVs.",
                3,
                60,
                82
        ));
        add(items, new Definition(
                "zerodha.max-concurrent-requests",
                "Zerodha concurrent requests",
                String.valueOf(zerodhaMaxConcurrentRequests),
                "integer",
                "Maximum live Zerodha requests allowed at the same time. Keep conservative unless you confirm Kite rate limits.",
                1,
                3,
                90
        ));
        add(items, new Definition(
                "zerodha.stock-universe-limit",
                "Zerodha stock universe limit",
                String.valueOf(zerodhaStockUniverseLimit),
                "integer",
                "Maximum NSE stocks loaded into one live scan universe before candidate filtering.",
                20,
                1000,
                95
        ));
        add(items, new Definition(
                "zerodha.min-request-interval-ms",
                "Zerodha request spacing ms",
                String.valueOf(zerodhaMinRequestIntervalMs),
                "integer",
                "Minimum delay between Zerodha API calls during live scans.",
                100,
                2000,
                100
        ));
        add(items, new Definition(
                "positions.review-parallelism",
                "Position review workers",
                String.valueOf(Math.max(1, positionReviewParallelism)),
                "integer",
                "Maximum open positions reviewed at the same time. Keep this conservative because each review still uses candle data.",
                1,
                8,
                105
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
                "Primary approved official announcement RSS template for scheduled ingestion.",
                0,
                0,
                150,
                false
        ));
        add(items, new Definition(
                "signals.announcements-rss-url-templates",
                "Extra announcement RSS templates",
                clean(announcementsRssUrlTemplates),
                "text",
                "Optional comma-separated official announcement RSS templates, such as financial results, board meetings, and corporate actions.",
                0,
                0,
                155,
                false
        ));
        add(items, new Definition(
                "signals.announcements-ingestion.enabled",
                "Announcement scheduled ingestion",
                String.valueOf(announcementIngestionEnabled),
                "text",
                "Set true to enable scheduled official announcement ingestion; Run Now works even when this is false.",
                0,
                0,
                160,
                false
        ));
        add(items, new Definition(
                "signals.announcements-ingestion.fixed-delay-minutes",
                "Announcement ingestion delay minutes",
                String.valueOf(Math.max(5, announcementIngestionDelayMinutes)),
                "integer",
                "Delay between scheduled official announcement ingestion runs.",
                5,
                1440,
                165
        ));
        add(items, new Definition(
                "signals.announcements-ingestion.symbols",
                "Announcement ingestion symbols",
                clean(announcementIngestionSymbols),
                "text",
                "Comma-separated NSE symbols checked by official announcement ingestion.",
                0,
                0,
                170,
                false
        ));
        add(items, new Definition(
                "signals.institutional.automated-data-url-template",
                "Institutional automated data URL",
                clean(institutionalAutomatedDataUrlTemplate),
                "text",
                "Canonical JSON/CSV endpoint with optional {symbol}; failures safely use configured manual evidence.",
                0,
                0,
                179,
                false
        ));
        add(items, new Definition(
                "signals.institutional.fii-dii-url",
                "Institutional FII/DII URL",
                clean(institutionalFiiDiiUrl),
                "text",
                "Approved official/source URL used by Institutional Flow Agent for FII/DII activity reference.",
                0,
                0,
                180,
                false
        ));
        add(items, new Definition(
                "signals.institutional.bulk-block-deals-url",
                "Institutional large-deal URL",
                clean(institutionalBulkBlockDealsUrl),
                "text",
                "Approved official/source URL used by Institutional Flow Agent for large-deal reference.",
                0,
                0,
                181,
                false
        ));
        add(items, new Definition(
                "signals.institutional.large-deals-url",
                "Institutional large deals URL",
                clean(institutionalLargeDealsUrl),
                "text",
                "Approved official/source URL used by Institutional Flow Agent for large deals reference.",
                0,
                0,
                182,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.fii-net-value-crore",
                "FII net value crore",
                clean(institutionalFiiNetValueCrore),
                "text",
                "Approved latest FII net value in crore. Leave blank unless verified from an official/vendor source.",
                0,
                0,
                183,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.dii-net-value-crore",
                "DII net value crore",
                clean(institutionalDiiNetValueCrore),
                "text",
                "Approved latest DII net value in crore. Leave blank unless verified from an official/vendor source.",
                0,
                0,
                184,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.bulk-deal-symbols",
                "Large deal symbols",
                clean(institutionalBulkDealSymbols),
                "text",
                "Comma-separated symbols with verified large-deal evidence.",
                0,
                0,
                185,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.block-deal-symbols",
                "Additional large deal symbols",
                clean(institutionalBlockDealSymbols),
                "text",
                "Comma-separated symbols with additional verified large-deal evidence.",
                0,
                0,
                186,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.delivery-percent-by-symbol",
                "Delivery percent by symbol",
                clean(institutionalDeliveryPercentBySymbol),
                "text",
                "Symbol-to-value map, for example RELIANCE:58.2,TCS:61.0. Use only approved verified values.",
                0,
                0,
                187,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.oi-change-percent-by-symbol",
                "OI change percent by symbol",
                clean(institutionalOiChangePercentBySymbol),
                "text",
                "Symbol-to-value map, for example RELIANCE:12.5,TCS:-8.0. Use only approved verified values.",
                0,
                0,
                188,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.long-buildup-symbols",
                "Long buildup symbols",
                clean(institutionalLongBuildupSymbols),
                "text",
                "Comma-separated symbols with verified long buildup evidence.",
                0,
                0,
                189,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.short-buildup-symbols",
                "Short buildup symbols",
                clean(institutionalShortBuildupSymbols),
                "text",
                "Comma-separated symbols with verified short buildup evidence.",
                0,
                0,
                190,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.short-covering-symbols",
                "Short covering symbols",
                clean(institutionalShortCoveringSymbols),
                "text",
                "Comma-separated symbols with verified short covering evidence.",
                0,
                0,
                191,
                false
        ));
        add(items, new Definition(
                "signals.institutional.manual.long-unwinding-symbols",
                "Long unwinding symbols",
                clean(institutionalLongUnwindingSymbols),
                "text",
                "Comma-separated symbols with verified long unwinding evidence.",
                0,
                0,
                192,
                false
        ));
        add(items, new Definition("signals.options.automated-data-url-template", "Options automated data URL",
                clean(optionsAutomatedDataUrlTemplate), "text",
                "Canonical JSON/CSV option-chain endpoint with optional {symbol}; use an approved or licensed provider.",
                0, 0, 200, false));
        add(items, new Definition("signals.options.fno-symbols", "F&O symbols", clean(optionsFnoSymbols), "text",
                "Comma-separated verified F&O symbols. Symbols with supplied options evidence are treated as applicable automatically.",
                0, 0, 201, false));
        add(items, new Definition("signals.options.manual.pcr-by-symbol", "PCR by symbol", clean(optionsPcrBySymbol), "text",
                "Verified Put Call Ratio map, for example RELIANCE:1.2,TCS:0.8.", 0, 0, 202, false));
        add(items, new Definition("signals.options.manual.max-pain-by-symbol", "Max pain by symbol", clean(optionsMaxPainBySymbol), "text",
                "Verified max-pain strike map.", 0, 0, 203, false));
        add(items, new Definition("signals.options.manual.call-writing-strike-by-symbol", "Call writing strike by symbol",
                clean(optionsCallWritingBySymbol), "text", "Verified strongest call-writing strike map.", 0, 0, 204, false));
        add(items, new Definition("signals.options.manual.put-writing-strike-by-symbol", "Put writing strike by symbol",
                clean(optionsPutWritingBySymbol), "text", "Verified strongest put-writing strike map.", 0, 0, 205, false));
        add(items, new Definition("signals.options.manual.support-strike-by-symbol", "Options support by symbol",
                clean(optionsSupportBySymbol), "text", "Verified options-derived support strike map.", 0, 0, 206, false));
        add(items, new Definition("signals.options.manual.resistance-strike-by-symbol", "Options resistance by symbol",
                clean(optionsResistanceBySymbol), "text", "Verified options-derived resistance strike map.", 0, 0, 207, false));
        add(items, new Definition("signals.options.manual.call-oi-change-percent-by-symbol", "Call OI change by symbol",
                clean(optionsCallOiChangeBySymbol), "text", "Verified call open-interest percentage change map.", 0, 0, 208, false));
        add(items, new Definition("signals.options.manual.put-oi-change-percent-by-symbol", "Put OI change by symbol",
                clean(optionsPutOiChangeBySymbol), "text", "Verified put open-interest percentage change map.", 0, 0, 209, false));
        add(items, new Definition("signals.options.manual.unusual-activity-symbols", "Unusual options activity symbols",
                clean(optionsUnusualActivitySymbols), "text", "Comma-separated symbols with verified unusual options activity.",
                0, 0, 210, false));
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
