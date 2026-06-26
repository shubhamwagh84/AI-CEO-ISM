package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class ConfiguredInstitutionalFlowDataProvider implements InstitutionalFlowDataProvider {
    private final AppSettingsService appSettingsService;
    private final String fiiNetValueCrore;
    private final String diiNetValueCrore;
    private final String bulkDealSymbols;
    private final String blockDealSymbols;
    private final String deliveryPercentBySymbol;
    private final String oiChangePercentBySymbol;
    private final String longBuildupSymbols;
    private final String shortBuildupSymbols;
    private final String shortCoveringSymbols;
    private final String longUnwindingSymbols;

    public ConfiguredInstitutionalFlowDataProvider(
            AppSettingsService appSettingsService,
            @Value("${app.signals.institutional.manual.fii-net-value-crore:}") String fiiNetValueCrore,
            @Value("${app.signals.institutional.manual.dii-net-value-crore:}") String diiNetValueCrore,
            @Value("${app.signals.institutional.manual.bulk-deal-symbols:}") String bulkDealSymbols,
            @Value("${app.signals.institutional.manual.block-deal-symbols:}") String blockDealSymbols,
            @Value("${app.signals.institutional.manual.delivery-percent-by-symbol:}") String deliveryPercentBySymbol,
            @Value("${app.signals.institutional.manual.oi-change-percent-by-symbol:}") String oiChangePercentBySymbol,
            @Value("${app.signals.institutional.manual.long-buildup-symbols:}") String longBuildupSymbols,
            @Value("${app.signals.institutional.manual.short-buildup-symbols:}") String shortBuildupSymbols,
            @Value("${app.signals.institutional.manual.short-covering-symbols:}") String shortCoveringSymbols,
            @Value("${app.signals.institutional.manual.long-unwinding-symbols:}") String longUnwindingSymbols
    ) {
        this.appSettingsService = appSettingsService;
        this.fiiNetValueCrore = clean(fiiNetValueCrore);
        this.diiNetValueCrore = clean(diiNetValueCrore);
        this.bulkDealSymbols = clean(bulkDealSymbols);
        this.blockDealSymbols = clean(blockDealSymbols);
        this.deliveryPercentBySymbol = clean(deliveryPercentBySymbol);
        this.oiChangePercentBySymbol = clean(oiChangePercentBySymbol);
        this.longBuildupSymbols = clean(longBuildupSymbols);
        this.shortBuildupSymbols = clean(shortBuildupSymbols);
        this.shortCoveringSymbols = clean(shortCoveringSymbols);
        this.longUnwindingSymbols = clean(longUnwindingSymbols);
    }

    @Override
    public InstitutionalFlowData data(String symbol) {
        String normalized = normalize(symbol);
        Double fiiNet = doubleSetting("signals.institutional.manual.fii-net-value-crore", fiiNetValueCrore);
        Double diiNet = doubleSetting("signals.institutional.manual.dii-net-value-crore", diiNetValueCrore);
        Boolean bulkDeal = booleanForSymbol("signals.institutional.manual.bulk-deal-symbols", bulkDealSymbols, normalized);
        Boolean blockDeal = booleanForSymbol("signals.institutional.manual.block-deal-symbols", blockDealSymbols, normalized);
        Double delivery = mappedDouble("signals.institutional.manual.delivery-percent-by-symbol", deliveryPercentBySymbol, normalized);
        Double oiChange = mappedDouble("signals.institutional.manual.oi-change-percent-by-symbol", oiChangePercentBySymbol, normalized);
        String buildup = buildup(normalized);

        List<String> evidence = new ArrayList<>();
        addValue(evidence, "FII net value", fiiNet, " crore");
        addValue(evidence, "DII net value", diiNet, " crore");
        addBoolean(evidence, "Bulk deal found", bulkDeal);
        addBoolean(evidence, "Block deal found", blockDeal);
        addValue(evidence, "Delivery percentage", delivery, "%");
        addValue(evidence, "Open interest change", oiChange, "%");
        if (!buildup.isBlank()) {
            evidence.add("Futures buildup: " + buildup);
        }

        List<String> warnings = evidence.isEmpty()
                ? List.of("No configured numeric institutional-flow values are available for " + normalized + ".")
                : List.of("Institutional-flow values are configured inputs; confirm freshness against the approved source before trading.");

        return new InstitutionalFlowData(
                normalized,
                evidence.isEmpty() ? "unavailable" : "configured-data",
                fiiNet,
                diiNet,
                bulkDeal,
                blockDeal,
                delivery,
                oiChange,
                buildup,
                evidence,
                warnings,
                OffsetDateTime.now()
        );
    }

    private String buildup(String symbol) {
        if (containsSymbol(setting("signals.institutional.manual.long-buildup-symbols", longBuildupSymbols), symbol)) {
            return "Long Build-up";
        }
        if (containsSymbol(setting("signals.institutional.manual.short-buildup-symbols", shortBuildupSymbols), symbol)) {
            return "Short Build-up";
        }
        if (containsSymbol(setting("signals.institutional.manual.short-covering-symbols", shortCoveringSymbols), symbol)) {
            return "Short Covering";
        }
        if (containsSymbol(setting("signals.institutional.manual.long-unwinding-symbols", longUnwindingSymbols), symbol)) {
            return "Long Unwinding";
        }
        return "";
    }

    private void addValue(List<String> evidence, String label, Double value, String suffix) {
        if (value != null) {
            evidence.add(label + ": " + value + suffix);
        }
    }

    private void addBoolean(List<String> evidence, String label, Boolean value) {
        if (Boolean.TRUE.equals(value)) {
            evidence.add(label + ": Yes");
        }
    }

    private Boolean booleanForSymbol(String key, String fallback, String symbol) {
        return containsSymbol(setting(key, fallback), symbol) ? Boolean.TRUE : null;
    }

    private Double mappedDouble(String key, String fallback, String symbol) {
        String values = setting(key, fallback);
        if (values.isBlank()) {
            return null;
        }
        for (String item : values.split(",")) {
            String[] parts = item.split(":", 2);
            if (parts.length == 2 && normalize(parts[0]).equals(symbol)) {
                return parseDouble(parts[1]).orElse(null);
            }
        }
        return null;
    }

    private Double doubleSetting(String key, String fallback) {
        return parseDouble(setting(key, fallback)).orElse(null);
    }

    private Optional<Double> parseDouble(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Double.parseDouble(value.trim()));
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }

    private boolean containsSymbol(String values, String symbol) {
        return Arrays.stream((values == null ? "" : values).split(","))
                .map(this::normalize)
                .anyMatch(symbol::equals);
    }

    private String setting(String key, String fallback) {
        return clean(appSettingsService.textValue(key, fallback));
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
