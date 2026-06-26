package com.aiceo.ism.signals;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class SignalSourceConfigurationService {
    private final AppSettingsService appSettingsService;
    private final String newsRssUrlTemplate;
    private final String researchRssUrlTemplate;
    private final String socialRssUrlTemplate;
    private final String announcementsRssUrlTemplate;
    private final String announcementsRssUrlTemplates;
    private final int announcementFreshnessHours;
    private final boolean announcementIngestionEnabled;
    private final int announcementIngestionDelayMinutes;
    private final List<String> announcementIngestionSymbols;
    private final int newsMaxSourceChecks;
    private final int researchMaxSourceChecks;
    private final int socialMaxSourceChecks;

    public SignalSourceConfigurationService(
            AppSettingsService appSettingsService,
            @Value("${app.signals.news-rss-url-template:}") String newsRssUrlTemplate,
            @Value("${app.signals.research-rss-url-template:}") String researchRssUrlTemplate,
            @Value("${app.signals.social-rss-url-template:}") String socialRssUrlTemplate,
            @Value("${app.signals.announcements-rss-url-template:}") String announcementsRssUrlTemplate,
            @Value("${app.signals.announcements-rss-url-templates:}") String announcementsRssUrlTemplates,
            @Value("${app.signals.announcements-freshness-hours:72}") int announcementFreshnessHours,
            @Value("${app.signals.announcements-ingestion.enabled:false}") boolean announcementIngestionEnabled,
            @Value("${app.signals.announcements-ingestion.fixed-delay-minutes:30}") int announcementIngestionDelayMinutes,
            @Value("${app.signals.announcements-ingestion.symbols:}") String announcementIngestionSymbols,
            @Value("${app.candidates.news.max-source-checks:8}") int newsMaxSourceChecks,
            @Value("${app.candidates.research.max-source-checks:8}") int researchMaxSourceChecks,
            @Value("${app.candidates.social.max-source-checks:5}") int socialMaxSourceChecks
    ) {
        this.appSettingsService = appSettingsService;
        this.newsRssUrlTemplate = clean(newsRssUrlTemplate);
        this.researchRssUrlTemplate = clean(researchRssUrlTemplate);
        this.socialRssUrlTemplate = clean(socialRssUrlTemplate);
        this.announcementsRssUrlTemplate = clean(announcementsRssUrlTemplate);
        this.announcementsRssUrlTemplates = clean(announcementsRssUrlTemplates);
        this.announcementFreshnessHours = Math.max(1, announcementFreshnessHours);
        this.announcementIngestionEnabled = announcementIngestionEnabled;
        this.announcementIngestionDelayMinutes = Math.max(5, announcementIngestionDelayMinutes);
        this.announcementIngestionSymbols = Arrays.stream((announcementIngestionSymbols == null ? "" : announcementIngestionSymbols).split(","))
                .map(String::trim)
                .filter(symbol -> !symbol.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .toList();
        this.newsMaxSourceChecks = Math.max(0, newsMaxSourceChecks);
        this.researchMaxSourceChecks = Math.max(0, researchMaxSourceChecks);
        this.socialMaxSourceChecks = Math.max(0, socialMaxSourceChecks);
    }

    public SignalSourceConfiguration status() {
        String newsTemplate = clean(appSettingsService.textValue("signals.news-rss-url-template", newsRssUrlTemplate));
        String researchTemplate = clean(appSettingsService.textValue("signals.research-rss-url-template", researchRssUrlTemplate));
        String socialTemplate = clean(appSettingsService.textValue("signals.social-rss-url-template", socialRssUrlTemplate));
        String announcementTemplate = clean(appSettingsService.textValue("signals.announcements-rss-url-template", announcementsRssUrlTemplate));
        String announcementTemplates = clean(appSettingsService.textValue("signals.announcements-rss-url-templates", announcementsRssUrlTemplates));
        boolean runtimeIngestionEnabled = enabled(appSettingsService.textValue("signals.announcements-ingestion.enabled", String.valueOf(announcementIngestionEnabled)));
        int runtimeDelay = appSettingsService.intValue("signals.announcements-ingestion.fixed-delay-minutes", announcementIngestionDelayMinutes);
        List<String> runtimeSymbols = symbols(appSettingsService.textValue("signals.announcements-ingestion.symbols", String.join(",", announcementIngestionSymbols)));
        return new SignalSourceConfiguration(
                !newsTemplate.isBlank(),
                !researchTemplate.isBlank(),
                !socialTemplate.isBlank(),
                !announcementTemplate.isBlank() || !announcementTemplates.isBlank(),
                appSettingsService.intValue("signals.announcements-freshness-hours", announcementFreshnessHours),
                runtimeIngestionEnabled,
                runtimeDelay,
                runtimeSymbols,
                appSettingsService.intValue("signals.news-max-source-checks", newsMaxSourceChecks),
                appSettingsService.intValue("signals.research-max-source-checks", researchMaxSourceChecks),
                appSettingsService.intValue("signals.social-max-source-checks", socialMaxSourceChecks),
                readinessMessage(announcementTemplate, announcementTemplates, runtimeSymbols, runtimeIngestionEnabled)
        );
    }

    private String readinessMessage(String announcementTemplate, String announcementTemplates, List<String> symbols, boolean ingestionEnabled) {
        boolean hasAnnouncementSource = !announcementTemplate.isBlank() || !announcementTemplates.isBlank();
        if (hasAnnouncementSource && !symbols.isEmpty() && ingestionEnabled) {
            return "Official announcement scheduled ingestion is configured and enabled.";
        }
        if (hasAnnouncementSource && !symbols.isEmpty()) {
            return "Official announcement source and symbols are configured; scheduled ingestion is disabled.";
        }
        return "Official announcement automation is not ready yet. Configure an approved source template and symbols first.";
    }

    private boolean enabled(String value) {
        return "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value) || "1".equals(value);
    }

    private List<String> symbols(String value) {
        return Arrays.stream((value == null ? "" : value).split(","))
                .map(String::trim)
                .filter(symbol -> !symbol.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .toList();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public record SignalSourceConfiguration(
            boolean newsRssConfigured,
            boolean researchRssConfigured,
            boolean socialRssConfigured,
            boolean announcementRssConfigured,
            int announcementFreshnessHours,
            boolean announcementIngestionEnabled,
            int announcementIngestionDelayMinutes,
            List<String> announcementIngestionSymbols,
            int newsMaxSourceChecks,
            int researchMaxSourceChecks,
            int socialMaxSourceChecks,
            String readinessMessage
    ) {
    }
}
