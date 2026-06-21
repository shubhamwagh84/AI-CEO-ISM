package com.aiceo.ism.scan;

public record ScanMetadata(
        String command,
        String scanType,
        String horizon,
        String agentPipeline,
        String resultType,
        String evaluationType,
        int resultLimit
) {
    public static ScanMetadata intraday(String command, int limit) {
        return new ScanMetadata(
                command,
                "INTRADAY",
                "TODAY",
                "INTRADAY_PIPELINE",
                "INTRADAY_OPPORTUNITY",
                "SAME_DAY_OUTCOME",
                limit
        );
    }

    public static ScanMetadata empty() {
        return new ScanMetadata(
                null,
                "INTRADAY",
                "TODAY",
                "INTRADAY_PIPELINE",
                "INTRADAY_OPPORTUNITY",
                "SAME_DAY_OUTCOME",
                0
        );
    }
}
