package com.aiceo.ism.ai;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class AiCallBudgetService {
    private final int maxCallsPerScan;
    private final int maxSymbolsPerScan;
    private final AppSettingsService appSettingsService;
    private final AtomicInteger calls = new AtomicInteger(0);
    private final Set<String> symbols = ConcurrentHashMap.newKeySet();
    private final ThreadLocal<Integer> scopedMaxCalls = new ThreadLocal<>();

    public AiCallBudgetService(
            @Value("${app.ai.max-calls-per-scan:12}") int maxCallsPerScan,
            @Value("${app.ai.max-symbols-per-scan:5}") int maxSymbolsPerScan,
            AppSettingsService appSettingsService
    ) {
        this.maxCallsPerScan = Math.max(0, maxCallsPerScan);
        this.maxSymbolsPerScan = Math.max(0, maxSymbolsPerScan);
        this.appSettingsService = appSettingsService;
    }

    public boolean tryAcquire() {
        return tryAcquire(0);
    }

    public boolean tryAcquire(int reservedCalls) {
        int effectiveLimit = Math.max(0, maxCallsPerScan() - Math.max(0, reservedCalls));
        while (true) {
            int current = calls.get();
            if (current >= effectiveLimit) {
                return false;
            }
            if (calls.compareAndSet(current, current + 1)) {
                return true;
            }
        }
    }

    public int used() {
        return calls.get();
    }

    public int maxCallsPerScan() {
        Integer scoped = scopedMaxCalls.get();
        if (scoped != null) {
            return Math.max(0, scoped);
        }
        return appSettingsService.intValue("ai.max-calls-per-scan", maxCallsPerScan);
    }

    public void setScopedMaxCalls(Integer value) {
        if (value == null) {
            scopedMaxCalls.remove();
            return;
        }
        scopedMaxCalls.set(Math.max(0, value));
    }

    public boolean symbolAllowed(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return true;
        }
        String normalized = symbol.trim().toUpperCase();
        if (symbols.contains(normalized)) {
            return true;
        }
        synchronized (symbols) {
            if (symbols.contains(normalized)) {
                return true;
            }
            if (symbols.size() >= maxSymbolsPerScan()) {
                return false;
            }
            symbols.add(normalized);
            return true;
        }
    }

    public int maxSymbolsPerScan() {
        return appSettingsService.intValue("ai.max-symbols-per-scan", maxSymbolsPerScan);
    }

    public void reset() {
        calls.set(0);
        symbols.clear();
        scopedMaxCalls.remove();
    }

    public void clear() {
        reset();
    }
}
