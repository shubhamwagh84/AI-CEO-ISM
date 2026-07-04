package com.aiceo.ism.signals;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@Primary
public class AutomatedOptionsDataProvider implements OptionsDataProvider {
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private final ConfiguredOptionsDataProvider fallback;
    private final AppSettingsService settings;
    private final ZerodhaOptionsChainSnapshotService zerodhaOptions;
    private final ObjectMapper mapper;
    private final HttpClient client;
    private final String configuredUrlTemplate;
    private final Map<String, CachedData> cache = new ConcurrentHashMap<>();

    public AutomatedOptionsDataProvider(
            ConfiguredOptionsDataProvider fallback,
            AppSettingsService settings,
            ZerodhaOptionsChainSnapshotService zerodhaOptions,
            ObjectMapper mapper,
            @Value("${app.signals.options.automated-data-url-template:}") String configuredUrlTemplate
    ) {
        this.fallback = fallback;
        this.settings = settings;
        this.zerodhaOptions = zerodhaOptions;
        this.mapper = mapper;
        this.configuredUrlTemplate = clean(configuredUrlTemplate);
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    @Override
    public OptionsData data(String symbol) {
        return externalOrFallback(symbol);
    }

    @Override
    public OptionsData data(String symbol, double currentPrice) {
        String normalized = normalize(symbol);
        if (currentPrice > 0) {
            OptionsChainSnapshot snapshot = zerodhaOptions.snapshot(normalized, currentPrice);
            if (snapshot.hasLiveEvidence() || snapshot.notApplicable() || snapshot.sourceStatus().startsWith("stale")) {
                return fromSnapshot(snapshot);
            }
            OptionsData fallbackData = externalOrFallback(normalized);
            if (fallbackData.hasEvidence()) {
                List<String> warnings = new ArrayList<>(fallbackData.warnings());
                warnings.addAll(snapshot.warnings());
                return new OptionsData(fallbackData.symbol(), fallbackData.fnoApplicable(), fallbackData.sourceStatus(),
                        fallbackData.putCallRatio(), fallbackData.maxPain(), fallbackData.callWritingStrike(),
                        fallbackData.putWritingStrike(), fallbackData.supportStrike(), fallbackData.resistanceStrike(),
                        fallbackData.callOiChangePercent(), fallbackData.putOiChangePercent(), fallbackData.unusualActivity(),
                        fallbackData.evidence(), warnings, fallbackData.lastUpdated());
            }
            return fromSnapshot(snapshot);
        }
        return externalOrFallback(normalized);
    }

    private OptionsData externalOrFallback(String symbol) {
        String normalized = normalize(symbol);
        String template = clean(settings.textValue("signals.options.automated-data-url-template", configuredUrlTemplate));
        if (template.isBlank()) return fallback.data(normalized);
        OffsetDateTime now = OffsetDateTime.now();
        CachedData cached = cache.get(normalized);
        if (cached != null && cached.expiresAt().isAfter(now)) return cached.data();
        try {
            String url = template.replace("{symbol}", URLEncoder.encode(normalized, StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/json,text/csv,text/plain")
                    .header("User-Agent", "AI-CEO-ISM/1.0").GET().build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return fallbackWithWarning(normalized, "Automated options endpoint returned HTTP " + response.statusCode() + ".");
            }
            OptionsData parsed = parse(normalized, response.body(), response.headers().firstValue("content-type").orElse(""));
            if (!parsed.hasEvidence()) return fallbackWithWarning(normalized, "Automated options response had no usable evidence.");
            cache.put(normalized, new CachedData(parsed, now.plus(CACHE_TTL)));
            return parsed;
        } catch (Exception exception) {
            return fallbackWithWarning(normalized, "Automated options source failed; configured fallback is being used.");
        }
    }

    private OptionsData fromSnapshot(OptionsChainSnapshot snapshot) {
        return new OptionsData(
                snapshot.symbol(),
                !snapshot.notApplicable(),
                snapshot.sourceStatus(),
                snapshot.putCallRatio(),
                snapshot.maxPain(),
                snapshot.callWritingStrike(),
                snapshot.putWritingStrike(),
                snapshot.supportStrike(),
                snapshot.resistanceStrike(),
                snapshot.callOiChangePercent(),
                snapshot.putOiChangePercent(),
                Boolean.TRUE.equals(snapshot.unusualActivity()),
                snapshot.evidence(),
                snapshot.warnings(),
                snapshot.fetchedAt()
        );
    }

    private OptionsData parse(String symbol, String body, String contentType) throws Exception {
        if (contentType.toLowerCase(Locale.ROOT).contains("json") || body.stripLeading().startsWith("{") || body.stripLeading().startsWith("[")) {
            JsonNode row = matching(mapper.readTree(body), symbol);
            if (row == null) return empty(symbol, "No matching symbol in options JSON.");
            return build(symbol, number(row, "putCallRatio"), number(row, "maxPain"),
                    number(row, "callWritingStrike"), number(row, "putWritingStrike"),
                    number(row, "supportStrike"), number(row, "resistanceStrike"),
                    number(row, "callOiChangePercent"), number(row, "putOiChangePercent"), bool(row, "unusualActivity"));
        }
        return parseCsv(symbol, body);
    }

    private JsonNode matching(JsonNode root, String symbol) {
        if (root.isObject() && root.has("data")) return matching(root.get("data"), symbol);
        if (root.isObject()) {
            String rowSymbol = text(root, "symbol");
            return rowSymbol.isBlank() || normalize(rowSymbol).equals(symbol) ? root : null;
        }
        if (root.isArray()) for (JsonNode row : root) if (normalize(text(row, "symbol")).equals(symbol)) return row;
        return null;
    }

    private OptionsData parseCsv(String symbol, String body) {
        List<String> lines = body.lines().filter(line -> !line.isBlank()).toList();
        if (lines.size() < 2) return empty(symbol, "Options CSV has no data rows.");
        List<String> headers = csv(lines.get(0)).stream().map(this::canonical).toList();
        for (int i = 1; i < lines.size(); i++) {
            List<String> values = csv(lines.get(i));
            if (!normalize(value(headers, values, "symbol")).equals(symbol)) continue;
            return build(symbol, decimal(value(headers, values, "putcallratio")), decimal(value(headers, values, "maxpain")),
                    decimal(value(headers, values, "callwritingstrike")), decimal(value(headers, values, "putwritingstrike")),
                    decimal(value(headers, values, "supportstrike")), decimal(value(headers, values, "resistancestrike")),
                    decimal(value(headers, values, "calloichangepercent")), decimal(value(headers, values, "putoichangepercent")),
                    Boolean.TRUE.equals(flag(value(headers, values, "unusualactivity"))));
        }
        return empty(symbol, "No matching symbol in options CSV.");
    }

    private OptionsData build(String symbol, Double pcr, Double maxPain, Double callWriting, Double putWriting,
            Double support, Double resistance, Double callOi, Double putOi, boolean unusual) {
        List<String> evidence = new ArrayList<>();
        add(evidence, "Put Call Ratio", pcr, ""); add(evidence, "Max pain", maxPain, "");
        add(evidence, "Call writing strike", callWriting, ""); add(evidence, "Put writing strike", putWriting, "");
        add(evidence, "Options support", support, ""); add(evidence, "Options resistance", resistance, "");
        add(evidence, "Call OI change", callOi, "%"); add(evidence, "Put OI change", putOi, "%");
        if (unusual) evidence.add("Unusual options activity: detected");
        return new OptionsData(symbol, true, evidence.isEmpty() ? "unavailable" : "live-external", pcr, maxPain,
                callWriting, putWriting, support, resistance, callOi, putOi, unusual, evidence, List.of(), OffsetDateTime.now());
    }

    private OptionsData fallbackWithWarning(String symbol, String warning) {
        OptionsData data = fallback.data(symbol);
        List<String> warnings = new ArrayList<>(data.warnings()); warnings.add(warning);
        return new OptionsData(data.symbol(), data.fnoApplicable(), data.sourceStatus(), data.putCallRatio(), data.maxPain(),
                data.callWritingStrike(), data.putWritingStrike(), data.supportStrike(), data.resistanceStrike(),
                data.callOiChangePercent(), data.putOiChangePercent(), data.unusualActivity(), data.evidence(), warnings, data.lastUpdated());
    }

    private OptionsData empty(String symbol, String warning) {
        return new OptionsData(symbol, true, "unavailable", null, null, null, null, null, null, null, null, false,
                List.of(), List.of(warning), OffsetDateTime.now());
    }

    private List<String> csv(String line) {
        List<String> values = new ArrayList<>(); StringBuilder current = new StringBuilder(); boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') { if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') { current.append('"'); i++; } else quoted = !quoted; }
            else if (c == ',' && !quoted) { values.add(current.toString().trim()); current.setLength(0); }
            else current.append(c);
        }
        values.add(current.toString().trim()); return values;
    }

    private String value(List<String> headers, List<String> values, String header) { int i = headers.indexOf(header); return i >= 0 && i < values.size() ? values.get(i) : ""; }
    private String canonical(String value) { return clean(value).replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT); }
    private Double number(JsonNode node, String field) { JsonNode value = node.get(field); return value != null && value.isNumber() ? value.asDouble() : null; }
    private boolean bool(JsonNode node, String field) { JsonNode value = node.get(field); return value != null && value.asBoolean(false); }
    private String text(JsonNode node, String field) { JsonNode value = node.get(field); return value == null ? "" : value.asText("").trim(); }
    private Double decimal(String value) { try { return value.isBlank() ? null : Double.parseDouble(value.replace(",", "")); } catch (NumberFormatException e) { return null; } }
    private Boolean flag(String value) { return value.isBlank() ? null : List.of("true", "yes", "1", "y").contains(value.toLowerCase(Locale.ROOT)); }
    private void add(List<String> evidence, String label, Double value, String suffix) { if (value != null) evidence.add(label + ": " + value + suffix); }
    private String normalize(String value) { return clean(value).toUpperCase(Locale.ROOT); }
    private String clean(String value) { return value == null ? "" : value.trim(); }
    private record CachedData(OptionsData data, OffsetDateTime expiresAt) { }
}
