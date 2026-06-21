package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;

@Service
public class ScanJobService {
    private final ScanService scanService;
    private final ScanJobRepository scanJobRepository;
    private final ExecutorService executorService;

    public ScanJobService(ScanService scanService, ScanJobRepository scanJobRepository) {
        this.scanService = scanService;
        this.scanJobRepository = scanJobRepository;
        this.executorService = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "intraday-scan-worker");
            thread.setDaemon(true);
            return thread;
        });
    }

    public ScanJobStatus startIntradayScan(ScanRequest request) {
        Optional<ScanJobStatus> activeJob = scanJobRepository.activeJob();
        if (activeJob.isPresent()) {
            return activeJob.get();
        }

        ScanRequest normalizedRequest = request == null ? new ScanRequest(null, null) : request;
        String jobId = UUID.randomUUID().toString();
        ScanJobStatus queued = ScanJobStatus.queued(jobId, normalizedRequest, OffsetDateTime.now());
        scanJobRepository.insert(queued);

        executorService.submit(() -> runJob(jobId, normalizedRequest));
        return queued;
    }

    public Optional<ScanJobStatus> find(String jobId) {
        return scanJobRepository.find(jobId);
    }

    public Optional<ScanJobStatus> activeJob() {
        return scanJobRepository.activeJob();
    }

    private void runJob(String jobId, ScanRequest request) {
        OffsetDateTime startedAt = OffsetDateTime.now();
        update(jobId, current(jobId).running(new ScanProgressUpdate(5, "Starting intraday scan."), startedAt));
        try {
            ScanResult result = scanService.runIntradayScan(request, progress -> {
                ScanJobStatus current = current(jobId);
                update(jobId, current.running(progress, startedAt));
            });
            update(jobId, current(jobId).completed(result, OffsetDateTime.now()));
        } catch (RuntimeException exception) {
            update(jobId, current(jobId).failed(exception, OffsetDateTime.now()));
        }
    }

    private ScanJobStatus current(String jobId) {
        return scanJobRepository.find(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Scan job not found."));
    }

    private void update(String jobId, ScanJobStatus status) {
        scanJobRepository.update(status);
    }

    @EventListener(ApplicationReadyEvent.class)
    void markInterruptedJobsFailed() {
        scanJobRepository.failInterruptedJobs();
    }

    @PreDestroy
    void shutdown() {
        executorService.shutdownNow();
    }
}
