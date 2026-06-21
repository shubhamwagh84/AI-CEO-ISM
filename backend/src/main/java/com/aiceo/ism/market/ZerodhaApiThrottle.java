package com.aiceo.ism.market;

import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class ZerodhaApiThrottle {
    private final AppSettingsService appSettingsService;
    private final int defaultMaxConcurrentRequests;
    private final long defaultMinimumRequestIntervalMs;
    private final Object concurrencyLock = new Object();
    private final Object pacingLock = new Object();
    private int inFlightRequests;
    private long lastRequestAt;

    public ZerodhaApiThrottle(
            AppSettingsService appSettingsService,
            @Value("${app.zerodha.max-concurrent-requests:1}") int maxConcurrentRequests,
            @Value("${app.zerodha.min-request-interval-ms:400}") long minimumRequestIntervalMs
    ) {
        this.appSettingsService = appSettingsService;
        this.defaultMaxConcurrentRequests = Math.max(1, maxConcurrentRequests);
        this.defaultMinimumRequestIntervalMs = Math.max(0, minimumRequestIntervalMs);
    }

    public <T> T execute(Supplier<T> request) {
        boolean acquired = false;
        try {
            acquireSlot();
            acquired = true;
            pace();
            return request.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Zerodha API throttle.", exception);
        } finally {
            if (acquired) {
                releaseSlot();
            }
        }
    }

    private void acquireSlot() throws InterruptedException {
        synchronized (concurrencyLock) {
            while (inFlightRequests >= maxConcurrentRequests()) {
                concurrencyLock.wait();
            }
            inFlightRequests++;
        }
    }

    private void releaseSlot() {
        synchronized (concurrencyLock) {
            inFlightRequests = Math.max(0, inFlightRequests - 1);
            concurrencyLock.notifyAll();
        }
    }

    private void pace() throws InterruptedException {
        synchronized (pacingLock) {
            long now = System.currentTimeMillis();
            long elapsed = now - lastRequestAt;
            long waitMs = minimumRequestIntervalMs() - elapsed;
            if (waitMs > 0) {
                Thread.sleep(waitMs);
                now = System.currentTimeMillis();
            }
            lastRequestAt = now;
        }
    }

    private int maxConcurrentRequests() {
        return Math.max(1, appSettingsService.intValue("zerodha.max-concurrent-requests", defaultMaxConcurrentRequests));
    }

    private long minimumRequestIntervalMs() {
        return Math.max(0, appSettingsService.intValue("zerodha.min-request-interval-ms", (int) defaultMinimumRequestIntervalMs));
    }
}
