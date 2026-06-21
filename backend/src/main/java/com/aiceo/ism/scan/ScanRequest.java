package com.aiceo.ism.scan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.validation.constraints.Min;

public record ScanRequest(
        String command,
        @Min(1) Integer limit
) {
    private static final Pattern TOP_LIMIT_PATTERN = Pattern.compile("\\btop\\s+(\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_NUMBER_PATTERN = Pattern.compile("\\b(\\d+)\\b");

    public String normalizedCommand() {
        return command == null || command.isBlank()
                ? "CEO, scan today's top intraday opportunities"
                : command.trim();
    }

    public int normalizedLimit() {
        int requestedLimit = requestedLimit();
        return Math.max(1, requestedLimit);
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
