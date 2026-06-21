package com.aiceo.ism.ai;

import java.util.HashSet;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.settings.AppSettingsService;

@Service
public class AiCallBudgetService {
    private final int maxCallsPerScan;
    private final int maxSymbolsPerScan;
    private final AppSettingsService appSettingsService;
    private final ThreadLocal<Integer> calls = ThreadLocal.withInitial(() -> 0);
    private final ThreadLocal<Set<String>> symbols = ThreadLocal.withInitial(HashSet::new);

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
        int current = calls.get();
        int effectiveLimit = Math.max(0, maxCallsPerScan() - Math.max(0, reservedCalls));
        if (current >= effectiveLimit) {
            return false;
        }
        calls.set(current + 1);
        return true;
    }

    public int used() {
        return calls.get();
    }

    public int maxCallsPerScan() {
        return appSettingsService.intValue("ai.max-calls-per-scan", maxCallsPerScan);
    }

    public boolean symbolAllowed(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return true;
        }
        Set<String> currentSymbols = symbols.get();
        String normalized = symbol.trim().toUpperCase();
        if (currentSymbols.contains(normalized)) {
            return true;
        }
        if (currentSymbols.size() >= maxSymbolsPerScan()) {
            return false;
        }
        currentSymbols.add(normalized);
        return true;
    }

    public int maxSymbolsPerScan() {
        return appSettingsService.intValue("ai.max-symbols-per-scan", maxSymbolsPerScan);
    }

    public void reset() {
        calls.set(0);
        symbols.set(new HashSet<>());
    }

    public void clear() {
        calls.remove();
        symbols.remove();
    }
}
