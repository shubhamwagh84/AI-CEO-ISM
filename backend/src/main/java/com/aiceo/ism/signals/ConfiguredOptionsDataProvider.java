package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class ConfiguredOptionsDataProvider implements OptionsDataProvider {
    private final AppSettingsService settings;
    private final String fnoSymbols;
    private final String pcrBySymbol;
    private final String maxPainBySymbol;
    private final String callWritingBySymbol;
    private final String putWritingBySymbol;
    private final String supportBySymbol;
    private final String resistanceBySymbol;
    private final String callOiChangeBySymbol;
    private final String putOiChangeBySymbol;
    private final String unusualActivitySymbols;

    public ConfiguredOptionsDataProvider(
            AppSettingsService settings,
            @Value("${app.signals.options.fno-symbols:}") String fnoSymbols,
            @Value("${app.signals.options.manual.pcr-by-symbol:}") String pcrBySymbol,
            @Value("${app.signals.options.manual.max-pain-by-symbol:}") String maxPainBySymbol,
            @Value("${app.signals.options.manual.call-writing-strike-by-symbol:}") String callWritingBySymbol,
            @Value("${app.signals.options.manual.put-writing-strike-by-symbol:}") String putWritingBySymbol,
            @Value("${app.signals.options.manual.support-strike-by-symbol:}") String supportBySymbol,
            @Value("${app.signals.options.manual.resistance-strike-by-symbol:}") String resistanceBySymbol,
            @Value("${app.signals.options.manual.call-oi-change-percent-by-symbol:}") String callOiChangeBySymbol,
            @Value("${app.signals.options.manual.put-oi-change-percent-by-symbol:}") String putOiChangeBySymbol,
            @Value("${app.signals.options.manual.unusual-activity-symbols:}") String unusualActivitySymbols
    ) {
        this.settings = settings;
        this.fnoSymbols = fnoSymbols;
        this.pcrBySymbol = pcrBySymbol;
        this.maxPainBySymbol = maxPainBySymbol;
        this.callWritingBySymbol = callWritingBySymbol;
        this.putWritingBySymbol = putWritingBySymbol;
        this.supportBySymbol = supportBySymbol;
        this.resistanceBySymbol = resistanceBySymbol;
        this.callOiChangeBySymbol = callOiChangeBySymbol;
        this.putOiChangeBySymbol = putOiChangeBySymbol;
        this.unusualActivitySymbols = unusualActivitySymbols;
    }

    @Override
    public OptionsData data(String symbol) {
        String normalized = normalize(symbol);
        boolean applicable = contains(setting("signals.options.fno-symbols", fnoSymbols), normalized);
        Double pcr = mapped("signals.options.manual.pcr-by-symbol", pcrBySymbol, normalized);
        Double maxPain = mapped("signals.options.manual.max-pain-by-symbol", maxPainBySymbol, normalized);
        Double callWriting = mapped("signals.options.manual.call-writing-strike-by-symbol", callWritingBySymbol, normalized);
        Double putWriting = mapped("signals.options.manual.put-writing-strike-by-symbol", putWritingBySymbol, normalized);
        Double support = mapped("signals.options.manual.support-strike-by-symbol", supportBySymbol, normalized);
        Double resistance = mapped("signals.options.manual.resistance-strike-by-symbol", resistanceBySymbol, normalized);
        Double callOi = mapped("signals.options.manual.call-oi-change-percent-by-symbol", callOiChangeBySymbol, normalized);
        Double putOi = mapped("signals.options.manual.put-oi-change-percent-by-symbol", putOiChangeBySymbol, normalized);
        boolean unusual = contains(setting("signals.options.manual.unusual-activity-symbols", unusualActivitySymbols), normalized);
        boolean evidenceAvailable = pcr != null || maxPain != null || callWriting != null || putWriting != null
                || support != null || resistance != null || callOi != null || putOi != null || unusual;
        if (evidenceAvailable) applicable = true;

        List<String> evidence = new ArrayList<>();
        add(evidence, "Put Call Ratio", pcr, "");
        add(evidence, "Max pain", maxPain, "");
        add(evidence, "Call writing strike", callWriting, "");
        add(evidence, "Put writing strike", putWriting, "");
        add(evidence, "Options support", support, "");
        add(evidence, "Options resistance", resistance, "");
        add(evidence, "Call OI change", callOi, "%");
        add(evidence, "Put OI change", putOi, "%");
        if (unusual) evidence.add("Unusual options activity: detected");

        String status = evidenceAvailable ? "configured" : applicable ? "unavailable" : "not-applicable";
        List<String> warnings = evidenceAvailable ? List.of()
                : applicable ? List.of("No verified options values are configured for " + normalized + ".") : List.of();
        return new OptionsData(normalized, applicable, status, pcr, maxPain, callWriting, putWriting,
                support, resistance, callOi, putOi, unusual, evidence, warnings, OffsetDateTime.now());
    }

    private String setting(String key, String fallback) {
        return settings.textValue(key, fallback == null ? "" : fallback);
    }

    private Double mapped(String key, String fallback, String symbol) {
        for (String item : setting(key, fallback).split(",")) {
            String[] parts = item.trim().split(":", 2);
            if (parts.length == 2 && normalize(parts[0]).equals(symbol)) {
                try { return Double.parseDouble(parts[1].trim()); } catch (NumberFormatException ignored) { return null; }
            }
        }
        return null;
    }

    private boolean contains(String values, String symbol) {
        return Arrays.stream(values.split(",")).map(this::normalize).anyMatch(symbol::equals);
    }

    private void add(List<String> evidence, String label, Double value, String suffix) {
        if (value != null) evidence.add(label + ": " + value + suffix);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
