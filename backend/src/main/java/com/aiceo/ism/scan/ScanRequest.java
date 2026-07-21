package com.aiceo.ism.scan;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.validation.constraints.Min;

public record ScanRequest(
        String command,
        @Min(1) Integer limit,
        @Min(1) Integer universeLimit,
        String symbols,
        Boolean includeNifty,
        Boolean includeBulkDeals,
        Boolean includeBlockDeals,
        Boolean includeFnoStocks,
        Boolean includeTopGainers,
        Boolean includeTopLosers,
        Boolean includeVolumeShockers,
        Boolean includeTopVolume,
        Boolean includeOiStocks,
        String oiSymbols
) {
    private static final Pattern TOP_LIMIT_PATTERN = Pattern.compile("\\btop\\s+(\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_NUMBER_PATTERN = Pattern.compile("\\b(\\d+)\\b");

    public ScanRequest(String command, Integer limit) {
        this(command, limit, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public String normalizedCommand() {
        return command == null || command.isBlank()
                ? "CEO, scan today's top intraday opportunities"
                : command.trim();
    }

    public int normalizedLimit() {
        int requestedLimit = requestedLimit();
        return Math.max(1, requestedLimit);
    }

    public int requestedUniverseLimit() {
        return universeLimit == null ? 0 : universeLimit;
    }

    public boolean includeNiftyUniverse() {
        return includeNifty == null || includeNifty;
    }

    public boolean includeBulkDealStocks() {
        return includeBulkDeals == null || includeBulkDeals;
    }

    public boolean includeBlockDealStocks() {
        return includeBlockDeals == null || includeBlockDeals;
    }

    public boolean includeFnoStockUniverse() {
        return includeFnoStocks != null && includeFnoStocks;
    }

    public boolean includeTopGainersStocks() {
        return includeTopGainers != null && includeTopGainers;
    }

    public boolean includeTopLosersStocks() {
        return includeTopLosers != null && includeTopLosers;
    }

    public boolean includeVolumeShockerStocks() {
        return includeVolumeShockers != null && includeVolumeShockers;
    }

    public boolean includeTopVolumeStocks() {
        return includeTopVolume != null && includeTopVolume;
    }

    public boolean includeOiStockUniverse() {
        return includeOiStocks != null && includeOiStocks;
    }

    public List<String> normalizedSymbols() {
        return normalizeSymbolList(symbols);
    }

    public List<String> normalizedOiSymbols() {
        return normalizeSymbolList(oiSymbols);
    }

    private List<String> normalizeSymbolList(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return List.of();
        }
        return Arrays.stream(rawValue.split("[,\\n]"))
                .map(item -> item == null ? "" : item.trim().toUpperCase(Locale.ROOT))
                .map(item -> item.replace(" ", ""))
                .filter(item -> item.length() >= 2)
                .distinct()
                .toList();
    }

    public boolean hasCustomSymbols() {
        return !normalizedSymbols().isEmpty();
    }

    public int requestedLimit() {
        return limit == null ? limitFromCommand(normalizedCommand()) : limit;
    }

    private int limitFromCommand(String value) {
        Matcher topMatcher = TOP_LIMIT_PATTERN.matcher(value);
        if (topMatcher.find()) {
            return Integer.parseInt(topMatcher.group(1));
        }

        Matcher numberMatcher = ANY_NUMBER_PATTERN.matcher(value);
        if (numberMatcher.find()) {
            return Integer.parseInt(numberMatcher.group(1));
        }

        return 0;
    }
}
