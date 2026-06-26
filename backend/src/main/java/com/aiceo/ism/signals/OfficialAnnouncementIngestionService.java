package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class OfficialAnnouncementIngestionService {
    private static final String SOURCE_TYPE = "official-announcements";

    private final OfficialAnnouncementService announcementService;
    private final SignalIngestionRunRepository runRepository;
    private final AppSettingsService appSettingsService;
    private final StocksService stocksService;
    private final boolean enabled;
    private final int fixedDelayMinutes;
    private final List<String> configuredSymbols;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public OfficialAnnouncementIngestionService(
            OfficialAnnouncementService announcementService,
            SignalIngestionRunRepository runRepository,
            AppSettingsService appSettingsService,
            StocksService stocksService,
            @Value("${app.signals.announcements-ingestion.enabled:false}") boolean enabled,
            @Value("${app.signals.announcements-ingestion.fixed-delay-minutes:30}") int fixedDelayMinutes,
            @Value("${app.signals.announcements-ingestion.symbols:}") String symbols
    ) {
        this.announcementService = announcementService;
        this.runRepository = runRepository;
        this.appSettingsService = appSettingsService;
        this.stocksService = stocksService;
        this.enabled = enabled;
        this.fixedDelayMinutes = Math.max(5, fixedDelayMinutes);
        this.configuredSymbols = parseSymbols(symbols);
    }

    @Scheduled(fixedDelayString = "#{${app.signals.announcements-ingestion.fixed-delay-minutes:30} * 60000}")
    public void scheduledRun() {
        if (!runtimeEnabled()) {
            return;
        }
        run("scheduled");
    }

    public SignalIngestionRun run(String triggerType) {
        OffsetDateTime startedAt = OffsetDateTime.now();
        String runId = UUID.randomUUID().toString();
        SignalIngestionRun started = new SignalIngestionRun(
                runId,
                SOURCE_TYPE,
                cleanTrigger(triggerType),
                "running",
                startedAt,
                null,
                0,
                0,
                "Official announcement ingestion started.",
                null
        );
        runRepository.insertStarted(started);

        if (!running.compareAndSet(false, true)) {
            String message = "Another official announcement ingestion run is already active.";
            runRepository.complete(runId, "skipped", OffsetDateTime.now(), 0, 0, message, null);
            return latestOr(started);
        }

        try {
            List<String> symbols = runtimeSymbols();
            if (symbols.isEmpty()) {
                String message = "No symbols configured for official announcement ingestion.";
                runRepository.complete(runId, "skipped", OffsetDateTime.now(), 0, 0, message, null);
                return latestOr(started);
            }

            int ingested = 0;
            List<Stock> stocks = stocksService.listStocks(Math.max(100, symbols.size()));
            for (String symbol : symbols) {
                ingested += announcementService.ingestConfiguredFeed(symbol, companyName(symbol, stocks)).size();
            }
            String message = "Checked " + symbols.size() + " symbols and ingested " + ingested + " announcements.";
            runRepository.complete(runId, "success", OffsetDateTime.now(), symbols.size(), ingested, message, null);
            return latestOr(started);
        } catch (Exception exception) {
            String message = "Official announcement ingestion failed.";
            runRepository.complete(runId, "failed", OffsetDateTime.now(), runtimeSymbols().size(), 0, message, exception.getMessage());
            return latestOr(started);
        } finally {
            running.set(false);
        }
    }

    public IngestionStatus status() {
        return new IngestionStatus(
                runtimeEnabled(),
                runtimeDelayMinutes(),
                runtimeSymbols(),
                running.get(),
                runRepository.latest(SOURCE_TYPE).orElse(null),
                runRepository.recent(SOURCE_TYPE, 10)
        );
    }

    private boolean runtimeEnabled() {
        String value = appSettingsService.textValue("signals.announcements-ingestion.enabled", String.valueOf(enabled));
        return "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value) || "1".equals(value);
    }

    private int runtimeDelayMinutes() {
        return appSettingsService.intValue("signals.announcements-ingestion.fixed-delay-minutes", fixedDelayMinutes);
    }

    private List<String> runtimeSymbols() {
        return parseSymbols(appSettingsService.textValue("signals.announcements-ingestion.symbols", String.join(",", configuredSymbols)));
    }

    private List<String> parseSymbols(String symbols) {
        return Arrays.stream((symbols == null ? "" : symbols).split(","))
                .map(String::trim)
                .filter(symbol -> !symbol.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .toList();
    }

    private String companyName(String symbol, List<Stock> stocks) {
        return stocks.stream()
                .filter(stock -> stock.symbol().equalsIgnoreCase(symbol))
                .map(Stock::companyName)
                .findFirst()
                .orElse("");
    }

    private SignalIngestionRun latestOr(SignalIngestionRun fallback) {
        return runRepository.latest(SOURCE_TYPE).orElse(fallback);
    }

    private String cleanTrigger(String triggerType) {
        return triggerType == null || triggerType.isBlank() ? "manual" : triggerType.trim().toLowerCase();
    }

    public record IngestionStatus(
            boolean enabled,
            int fixedDelayMinutes,
            List<String> configuredSymbols,
            boolean running,
            SignalIngestionRun latestRun,
            List<SignalIngestionRun> recentRuns
    ) {
    }
}
