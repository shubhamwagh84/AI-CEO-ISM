package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class OfficialAnnouncementIngestionService {
    private static final String SOURCE_TYPE = "official-announcements";

    private final OfficialAnnouncementService announcementService;
    private final SignalIngestionRunRepository runRepository;
    private final boolean enabled;
    private final int fixedDelayMinutes;
    private final List<String> configuredSymbols;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public OfficialAnnouncementIngestionService(
            OfficialAnnouncementService announcementService,
            SignalIngestionRunRepository runRepository,
            @Value("${app.signals.announcements-ingestion.enabled:false}") boolean enabled,
            @Value("${app.signals.announcements-ingestion.fixed-delay-minutes:30}") int fixedDelayMinutes,
            @Value("${app.signals.announcements-ingestion.symbols:}") String symbols
    ) {
        this.announcementService = announcementService;
        this.runRepository = runRepository;
        this.enabled = enabled;
        this.fixedDelayMinutes = Math.max(5, fixedDelayMinutes);
        this.configuredSymbols = Arrays.stream((symbols == null ? "" : symbols).split(","))
                .map(String::trim)
                .filter(symbol -> !symbol.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .toList();
    }

    @Scheduled(fixedDelayString = "#{${app.signals.announcements-ingestion.fixed-delay-minutes:30} * 60000}")
    public void scheduledRun() {
        if (!enabled) {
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
            if (configuredSymbols.isEmpty()) {
                String message = "No symbols configured for official announcement ingestion.";
                runRepository.complete(runId, "skipped", OffsetDateTime.now(), 0, 0, message, null);
                return latestOr(started);
            }

            int ingested = 0;
            for (String symbol : configuredSymbols) {
                ingested += announcementService.ingestConfiguredFeed(symbol).size();
            }
            String message = "Checked " + configuredSymbols.size() + " symbols and ingested " + ingested + " announcements.";
            runRepository.complete(runId, "success", OffsetDateTime.now(), configuredSymbols.size(), ingested, message, null);
            return latestOr(started);
        } catch (Exception exception) {
            String message = "Official announcement ingestion failed.";
            runRepository.complete(runId, "failed", OffsetDateTime.now(), configuredSymbols.size(), 0, message, exception.getMessage());
            return latestOr(started);
        } finally {
            running.set(false);
        }
    }

    public IngestionStatus status() {
        return new IngestionStatus(
                enabled,
                fixedDelayMinutes,
                configuredSymbols,
                running.get(),
                runRepository.latest(SOURCE_TYPE).orElse(null),
                runRepository.recent(SOURCE_TYPE, 10)
        );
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
