package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.deals.InstitutionalFlowInputService;
import com.aiceo.ism.settings.AppSettingsService;

@Service
public class ConfiguredInstitutionalFlowDataProvider implements InstitutionalFlowDataProvider {
    private final AppSettingsService appSettingsService;
    private final InstitutionalFlowInputService institutionalFlowInputService;
    private final InstitutionalDerivativeFlowService derivativeFlowService;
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
            InstitutionalFlowInputService institutionalFlowInputService,
            InstitutionalDerivativeFlowService derivativeFlowService,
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
        this.institutionalFlowInputService = institutionalFlowInputService;
        this.derivativeFlowService = derivativeFlowService;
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
        Double storedFiiNet = institutionalFlowInputService.latestNetValue("FII");
        Double storedDiiNet = institutionalFlowInputService.latestNetValue("DII");
        boolean hasStoredFlow = institutionalFlowInputService.hasLatestFlow();
        Double fiiNet = storedFiiNet != null ? storedFiiNet : doubleSetting("signals.institutional.manual.fii-net-value-crore", fiiNetValueCrore);
        Double diiNet = storedDiiNet != null ? storedDiiNet : doubleSetting("signals.institutional.manual.dii-net-value-crore", diiNetValueCrore);
        Boolean bulkDeal = booleanForSymbol("signals.institutional.manual.bulk-deal-symbols", bulkDealSymbols, normalized);
        Boolean blockDeal = booleanForSymbol("signals.institutional.manual.block-deal-symbols", blockDealSymbols, normalized);
        Double delivery = mappedDouble("signals.institutional.manual.delivery-percent-by-symbol", deliveryPercentBySymbol, normalized);
        InstitutionalDerivativeFlow derivativeFlow = derivativeFlowService.flow(normalized);
        Double manualOiChange = mappedDouble("signals.institutional.manual.oi-change-percent-by-symbol", oiChangePercentBySymbol, normalized);
        Double oiChange = derivativeFlow.openInterestChangePercent() != null ? derivativeFlow.openInterestChangePercent() : manualOiChange;
        String manualBuildup = buildup(normalized);
        String buildup = derivativeFlow.futuresBuildUp().isBlank() ? manualBuildup : derivativeFlow.futuresBuildUp();

        List<String> evidence = new ArrayList<>();
        if (hasStoredFlow) {
            evidence.add("FII/DII flow source: latest uploaded Institutional Deals input");
        }
        addValue(evidence, "FII net value", fiiNet, " crore");
        addValue(evidence, "DII net value", diiNet, " crore");
        addBoolean(evidence, "Bulk deal found", bulkDeal);
        addBoolean(evidence, "Block deal found", blockDeal);
        addValue(evidence, "Delivery percentage", delivery, "%");
        if (derivativeFlow.hasLiveEvidence()) {
            evidence.addAll(derivativeFlow.evidence());
        } else if ("partial-zerodha-oi".equalsIgnoreCase(derivativeFlow.sourceStatus())
                || "stale-zerodha-oi".equalsIgnoreCase(derivativeFlow.sourceStatus())) {
            evidence.addAll(derivativeFlow.evidence());
        } else if ("not-applicable".equalsIgnoreCase(derivativeFlow.sourceStatus())) {
            evidence.addAll(derivativeFlow.evidence());
        } else {
            addValue(evidence, "Open interest change", manualOiChange, "%");
        }
        if (!buildup.isBlank()) {
            evidence.add("Futures buildup: " + buildup);
        }
        List<String> warnings = new ArrayList<>();
        if (evidence.isEmpty()) {
            warnings.add("No configured numeric institutional-flow values are available for " + normalized + ".");
        } else if (hasStoredFlow) {
            warnings.add("FII/DII values are from the latest saved upload; confirm the source date before trading.");
        } else {
            warnings.add("Institutional-flow values are configured inputs; confirm freshness against the approved source before trading.");
        }
        warnings.addAll(derivativeFlow.warnings());

        String sourceStatus = sourceStatus(evidence.isEmpty(), hasStoredFlow, derivativeFlow);

        return new InstitutionalFlowData(
                normalized,
                sourceStatus,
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

    private String sourceStatus(boolean evidenceEmpty, boolean hasStoredFlow, InstitutionalDerivativeFlow derivativeFlow) {
        if (derivativeFlow.hasLiveEvidence()) {
            return "live-zerodha-oi";
        }
        if ("stale-zerodha-oi".equalsIgnoreCase(derivativeFlow.sourceStatus())) {
            return "stale-zerodha-oi";
        }
        if (evidenceEmpty) {
            return "unavailable";
        }
        return hasStoredFlow ? "stored-data" : "configured-data";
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
