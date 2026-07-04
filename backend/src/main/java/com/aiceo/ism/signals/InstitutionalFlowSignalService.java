package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class InstitutionalFlowSignalService {
    private final AppSettingsService appSettingsService;
    private final InstitutionalFlowDataProvider dataProvider;
    private final String fiiDiiUrl;
    private final String bulkBlockDealsUrl;
    private final String largeDealsUrl;

    public InstitutionalFlowSignalService(
            AppSettingsService appSettingsService,
            InstitutionalFlowDataProvider dataProvider,
            @Value("${app.signals.institutional.fii-dii-url:}") String fiiDiiUrl,
            @Value("${app.signals.institutional.bulk-block-deals-url:}") String bulkBlockDealsUrl,
            @Value("${app.signals.institutional.large-deals-url:}") String largeDealsUrl
    ) {
        this.appSettingsService = appSettingsService;
        this.dataProvider = dataProvider;
        this.fiiDiiUrl = clean(fiiDiiUrl);
        this.bulkBlockDealsUrl = clean(bulkBlockDealsUrl);
        this.largeDealsUrl = clean(largeDealsUrl);
    }

    public InstitutionalFlowSignal signal(String symbol, String companyName) {
        OffsetDateTime now = OffsetDateTime.now();
        List<SourceItem> sourceItems = sourceItems(symbol, companyName, now);
        InstitutionalFlowData data = dataProvider.data(symbol);
        if (data.hasNumericEvidence()) {
            return signalFromData(symbol, companyName, data, sourceItems);
        }
        if (sourceItems.isEmpty()) {
            return new InstitutionalFlowSignal(
                    "Unavailable",
                    5,
                    "unavailable",
                    "Institutional flow source links are not configured yet.",
                    List.of(
                            "Required source: FII/DII official activity report",
                            "Required source: bulk deals and block deals official report",
                            "Required source: delivery percentage or futures OI provider"
                    ),
                    List.of("Configure approved institutional-flow sources before applying any institutional score uplift."),
                    List.of()
            );
        }

        List<String> evidence = new ArrayList<>();
        evidence.add("Official FII/DII source configured: " + configured(fiiDiiUrl(), "No"));
        evidence.add("Official bulk/block deal source configured: " + configured(bulkBlockDealsUrl(), "No"));
        evidence.add("Large deals source configured: " + configured(largeDealsUrl(), "No"));
        evidence.add("Symbol under review: " + normalize(symbol));
        evidence.add("Company under review: " + clean(companyName));

        return new InstitutionalFlowSignal(
                "Verification Needed",
                5,
                "official-link",
                "Official institutional-flow source links are attached, but no usable numeric institutional evidence was available for this symbol/request, so this agent does not apply confidence uplift.",
                evidence,
                List.of(
                        "Institutional source links are real, but no usable values were collected for this symbol/request.",
                        "No BUY/SELL uplift is applied until numeric institutional evidence is collected."
                ),
                sourceItems
        );
    }

    private InstitutionalFlowSignal signalFromData(String symbol, String companyName, InstitutionalFlowData data, List<SourceItem> sourceItems) {
        int score = score(data);
        String signal = signal(score, data);
        List<String> evidence = new ArrayList<>();
        evidence.add("Symbol under review: " + normalize(symbol));
        evidence.add("Company under review: " + clean(companyName));
        evidence.addAll(data.evidence());
        evidence.add("Official FII/DII source configured: " + configured(fiiDiiUrl(), "No"));
        evidence.add("Official bulk/block deal source configured: " + configured(bulkBlockDealsUrl(), "No"));

        List<String> warnings = new ArrayList<>(data.warnings());
        if (sourceItems.isEmpty()) {
            warnings.add("Numeric institutional-flow values are present, but official source links are not configured.");
        }

        return new InstitutionalFlowSignal(
                signal,
                score,
                data.sourceStatus(),
                summary(signal, data),
                evidence,
                warnings,
                sourceItems
        );
    }

    private int score(InstitutionalFlowData data) {
        int score = 5;
        if (positive(data.fiiNetValueCrore())) {
            score++;
        } else if (negative(data.fiiNetValueCrore())) {
            score--;
        }
        if (positive(data.diiNetValueCrore())) {
            score++;
        } else if (negative(data.diiNetValueCrore())) {
            score--;
        }
        if (Boolean.TRUE.equals(data.bulkDealFound())) {
            score++;
        }
        if (Boolean.TRUE.equals(data.blockDealFound())) {
            score++;
        }
        if (data.deliveryPercent() != null && data.deliveryPercent() >= 55) {
            score++;
        }
        if (data.openInterestChangePercent() != null && data.openInterestChangePercent() >= 8) {
            score++;
        } else if (data.openInterestChangePercent() != null && data.openInterestChangePercent() <= -8) {
            score--;
        }
        if ("Long Build-up".equalsIgnoreCase(data.futuresBuildUp()) || "Short Covering".equalsIgnoreCase(data.futuresBuildUp())) {
            score++;
        }
        if ("Short Build-up".equalsIgnoreCase(data.futuresBuildUp()) || "Long Unwinding".equalsIgnoreCase(data.futuresBuildUp())) {
            score--;
        }
        return Math.max(0, Math.min(10, score));
    }

    private String signal(int score, InstitutionalFlowData data) {
        if ("Short Build-up".equalsIgnoreCase(data.futuresBuildUp()) || score <= 4) {
            return "Bearish Institutional Flow";
        }
        if ("Long Build-up".equalsIgnoreCase(data.futuresBuildUp()) || score >= 7) {
            return "Bullish Institutional Flow";
        }
        return "Institutional Watch";
    }

    private String summary(String signal, InstitutionalFlowData data) {
        return signal + " based on configured institutional-flow values. QA and Confidence Engine can now use this as structured evidence.";
    }

    private boolean positive(Double value) {
        return value != null && value > 0;
    }

    private boolean negative(Double value) {
        return value != null && value < 0;
    }

    private List<SourceItem> sourceItems(String symbol, String companyName, OffsetDateTime now) {
        List<SourceItem> items = new ArrayList<>();
        addItem(items, "FII/FPI and DII activity", fiiDiiUrl(), now,
                "Official exchange report for institutional activity across market segments.");
        addItem(items, "Bulk and block deals", bulkBlockDealsUrl(), now,
                "Official exchange report for large disclosed deals. Review manually for " + label(symbol, companyName) + ".");
        addItem(items, "Live analysis large deals", largeDealsUrl(), now,
                "Official market-data page for large deals and related activity.");
        return items;
    }

    private void addItem(List<SourceItem> items, String title, String url, OffsetDateTime now, String summary) {
        if (url.isBlank()) {
            return;
        }
        items.add(new SourceItem(
                title,
                "NSE India",
                url,
                now,
                "official-link",
                "manual verification",
                summary
        ));
    }

    private String fiiDiiUrl() {
        return clean(appSettingsService.textValue("signals.institutional.fii-dii-url", fiiDiiUrl));
    }

    private String bulkBlockDealsUrl() {
        return clean(appSettingsService.textValue("signals.institutional.bulk-block-deals-url", bulkBlockDealsUrl));
    }

    private String largeDealsUrl() {
        return clean(appSettingsService.textValue("signals.institutional.large-deals-url", largeDealsUrl));
    }

    private String configured(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : "Yes";
    }

    private String label(String symbol, String companyName) {
        String normalized = normalize(symbol);
        String company = clean(companyName);
        if (company.isBlank()) {
            return normalized;
        }
        return normalized + " / " + company;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record InstitutionalFlowSignal(
            String signal,
            int score,
            String sourceStatus,
            String summary,
            List<String> evidence,
            List<String> warnings,
            List<SourceItem> sourceItems
    ) {
    }
}
