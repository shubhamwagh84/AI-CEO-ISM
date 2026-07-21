package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;

import org.springframework.stereotype.Service;

@Service
public class ScreenerJobService {
    private final ScreenerService screenerService;
    private final ExecutorService executorService;
    private final ConcurrentMap<String, ScreenerJobStatus> jobs = new ConcurrentHashMap<>();

    public ScreenerJobService(ScreenerService screenerService) {
        this.screenerService = screenerService;
        this.executorService = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "stock-finder-worker");
            thread.setDaemon(true);
            return thread;
        });
    }

    public ScreenerJobStatus start(ScanRequest request) {
        ScanRequest normalizedRequest = request == null ? new ScanRequest(null, null) : request;
        String jobId = UUID.randomUUID().toString();
        ScreenerJobStatus queued = ScreenerJobStatus.queued(jobId, normalizedRequest, OffsetDateTime.now());
        jobs.put(jobId, queued);
        executorService.submit(() -> runJob(jobId, normalizedRequest));
        return queued;
    }

    public Optional<ScreenerJobStatus> find(String jobId) {
        return Optional.ofNullable(jobs.get(jobId));
    }

    public Optional<ScreenerJobStatus> active() {
        return jobs.values().stream()
                .filter(status -> "queued".equals(status.status()) || "running".equals(status.status()))
                .max(Comparator.comparing(ScreenerJobStatus::createdAt));
    }

    private void runJob(String jobId, ScanRequest request) {
        OffsetDateTime startedAt = OffsetDateTime.now();
        update(jobId, current(jobId).running(new ScanProgressUpdate(5, "Starting Stock Finder."), startedAt));
        try {
            ScreenerResult result = screenerService.find(request, progress ->
                    update(jobId, current(jobId).running(progress, startedAt)));
            update(jobId, current(jobId).completed(result, OffsetDateTime.now()));
        } catch (RuntimeException exception) {
            update(jobId, current(jobId).failed(exception, OffsetDateTime.now()));
        }
    }

    private ScreenerJobStatus current(String jobId) {
        ScreenerJobStatus status = jobs.get(jobId);
        if (status == null) {
            throw new IllegalArgumentException("Stock Finder job not found.");
        }
        return status;
    }

    private void update(String jobId, ScreenerJobStatus status) {
        jobs.put(jobId, status);
    }

    @PreDestroy
    void shutdown() {
        executorService.shutdownNow();
    }
}
