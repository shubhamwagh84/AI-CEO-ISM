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
import java.util.Arrays;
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
public class AutomatedInstitutionalFlowDataProvider implements InstitutionalFlowDataProvider {
    private static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final ConfiguredInstitutionalFlowDataProvider fallbackProvider;
    private final AppSettingsService appSettingsService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String configuredUrlTemplate;
    private final Map<String, CachedData> cache = new ConcurrentHashMap<>();

    public AutomatedInstitutionalFlowDataProvider(
            ConfiguredInstitutionalFlowDataProvider fallbackProvider,
            AppSettingsService appSettingsService,
            ObjectMapper objectMapper,
            @Value("${app.signals.institutional.automated-data-url-template:}") String configuredUrlTemplate
    ) {
        this.fallbackProvider = fallbackProvider;
        this.appSettingsService = appSettingsService;
        this.objectMapper = objectMapper;
        this.configuredUrlTemplate = clean(configuredUrlTemplate);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public InstitutionalFlowData data(String symbol) {
        String normalized = normalize(symbol);
        String urlTemplate = clean(appSettingsService.textValue(
                "signals.institutional.automated-data-url-template",
                configuredUrlTemplate
        ));
        if (urlTemplate.isBlank()) {
            return fallbackProvider.data(normalized);
        }

        CachedData cached = cache.get(normalized);
        OffsetDateTime now = OffsetDateTime.now();
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.data();
        }

        try {
            String url = urlTemplate.replace("{symbol}", URLEncoder.encode(normalized, StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/json,text/csv,text/plain")
                    .header("User-Agent", "AI-CEO-ISM/1.0")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return fallbackWithWarning(normalized, "Automated institutional endpoint returned HTTP " + response.statusCode() + ".");
            }
            InstitutionalFlowData parsed = parse(normalized, response.body(), response.headers().firstValue("content-type").orElse(""));
            if (!parsed.hasNumericEvidence()) {
                return fallbackWithWarning(normalized, "Automated institutional response contained no usable numeric evidence.");
            }
            cache.put(normalized, new CachedData(parsed, now.plus(CACHE_TTL)));
            return parsed;
        } catch (Exception exception) {
            return fallbackWithWarning(normalized, "Automated institutional source failed; configured fallback is being used.");
        }
    }

    private InstitutionalFlowData parse(String symbol, String body, String contentType) throws Exception {
        if (contentType.toLowerCase(Locale.ROOT).contains("json") || body.stripLeading().startsWith("{") || body.stripLeading().startsWith("[")) {
            return parseJson(symbol, body);
        }
        return parseCsv(symbol, body);
    }

    private InstitutionalFlowData parseJson(String symbol, String body) throws Exception {
        JsonNode root = objectMapper.readTree(body);
        JsonNode row = matchingNode(root, symbol);
        if (row == null) {
            return empty(symbol, "No matching symbol was found in automated institutional JSON.");
        }
        return build(
                symbol,
                doubleValue(row, "fiiNetValueCrore"),
                doubleValue(row, "diiNetValueCrore"),
                booleanValue(row, "bulkDealFound"),
                booleanValue(row, "blockDealFound"),
                doubleValue(row, "deliveryPercent"),
                doubleValue(row, "openInterestChangePercent"),
                textValue(row, "futuresBuildUp")
        );
    }

    private JsonNode matchingNode(JsonNode root, String symbol) {
        if (root.isObject() && root.has("data")) {
            return matchingNode(root.get("data"), symbol);
        }
        if (root.isObject()) {
            String rowSymbol = textValue(root, "symbol");
            return rowSymbol.isBlank() || normalize(rowSymbol).equals(symbol) ? root : null;
        }
        if (root.isArray()) {
            for (JsonNode row : root) {
                if (normalize(textValue(row, "symbol")).equals(symbol)) {
                    return row;
                }
            }
        }
        return null;
    }

    private InstitutionalFlowData parseCsv(String symbol, String body) {
        List<String> lines = body.lines().filter(line -> !line.isBlank()).toList();
        if (lines.size() < 2) {
            return empty(symbol, "Automated institutional CSV has no data rows.");
        }
        List<String> headers = csvLine(lines.get(0)).stream().map(this::canonical).toList();
        for (int index = 1; index < lines.size(); index++) {
            List<String> values = csvLine(lines.get(index));
            String rowSymbol = value(headers, values, "symbol");
            if (!normalize(rowSymbol).equals(symbol)) {
                continue;
            }
            return build(
                    symbol,
                    parseDouble(value(headers, values, "fiinetvaluecrore")),
                    parseDouble(value(headers, values, "diinetvaluecrore")),
                    parseBoolean(value(headers, values, "bulkdealfound")),
                    parseBoolean(value(headers, values, "blockdealfound")),
                    parseDouble(value(headers, values, "deliverypercent")),
                    parseDouble(value(headers, values, "openinterestchangepercent")),
                    value(headers, values, "futuresbuildup")
            );
        }
        return empty(symbol, "No matching symbol was found in automated institutional CSV.");
    }

    private InstitutionalFlowData build(
            String symbol,
            Double fiiNet,
            Double diiNet,
            Boolean bulkDeal,
            Boolean blockDeal,
            Double delivery,
            Double oiChange,
            String buildup
    ) {
        List<String> evidence = new ArrayList<>();
        add(evidence, "FII net value", fiiNet, " crore");
        add(evidence, "DII net value", diiNet, " crore");
        if (Boolean.TRUE.equals(bulkDeal)) evidence.add("Bulk deal found: Yes");
        if (Boolean.TRUE.equals(blockDeal)) evidence.add("Block deal found: Yes");
        add(evidence, "Delivery percentage", delivery, "%");
        add(evidence, "Open interest change", oiChange, "%");
        if (buildup != null && !buildup.isBlank()) evidence.add("Futures buildup: " + buildup.trim());
        return new InstitutionalFlowData(
                symbol,
                evidence.isEmpty() ? "unavailable" : "live-external",
                fiiNet,
                diiNet,
                bulkDeal,
                blockDeal,
                delivery,
                oiChange,
                buildup,
                evidence,
                evidence.isEmpty() ? List.of("Automated institutional source returned no usable values.") : List.of(),
                OffsetDateTime.now()
        );
    }

    private InstitutionalFlowData fallbackWithWarning(String symbol, String warning) {
        InstitutionalFlowData fallback = fallbackProvider.data(symbol);
        List<String> warnings = new ArrayList<>(fallback.warnings());
        warnings.add(warning);
        return new InstitutionalFlowData(
                fallback.symbol(), fallback.sourceStatus(), fallback.fiiNetValueCrore(), fallback.diiNetValueCrore(),
                fallback.bulkDealFound(), fallback.blockDealFound(), fallback.deliveryPercent(),
                fallback.openInterestChangePercent(), fallback.futuresBuildUp(), fallback.evidence(), warnings, fallback.lastUpdated()
        );
    }

    private InstitutionalFlowData empty(String symbol, String warning) {
        return new InstitutionalFlowData(symbol, "unavailable", null, null, null, null, null, null, "", List.of(), List.of(warning), OffsetDateTime.now());
    }

    private List<String> csvLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < line.length(); index++) {
            char character = line.charAt(index);
            if (character == '"') {
                if (quoted && index + 1 < line.length() && line.charAt(index + 1) == '"') {
                    current.append('"');
                    index++;
                } else {
                    quoted = !quoted;
                }
            } else if (character == ',' && !quoted) {
                values.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(character);
            }
        }
        values.add(current.toString().trim());
        return values;
    }

    private String value(List<String> headers, List<String> values, String header) {
        int index = headers.indexOf(header);
        return index >= 0 && index < values.size() ? values.get(index) : "";
    }

    private String canonical(String value) {
        return value == null ? "" : value.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }

    private Double doubleValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || !value.isNumber() ? null : value.asDouble();
    }

    private Boolean booleanValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asBoolean();
    }

    private String textValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText("").trim();
    }

    private Double parseDouble(String value) {
        try {
            return value == null || value.isBlank() ? null : Double.parseDouble(value.replace(",", "").trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Boolean parseBoolean(String value) {
        if (value == null || value.isBlank()) return null;
        return Arrays.asList("true", "yes", "1", "y").contains(value.trim().toLowerCase(Locale.ROOT));
    }

    private void add(List<String> evidence, String label, Double value, String suffix) {
        if (value != null) evidence.add(label + ": " + value + suffix);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record CachedData(InstitutionalFlowData data, OffsetDateTime expiresAt) {
    }
}
