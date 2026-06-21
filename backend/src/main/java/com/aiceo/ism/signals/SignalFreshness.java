package com.aiceo.ism.signals;

import java.time.Duration;
import java.time.OffsetDateTime;

final class SignalFreshness {
    private SignalFreshness() {
    }

    static String fromPublishedAt(OffsetDateTime publishedAt, OffsetDateTime now) {
        if (publishedAt == null) {
            return "unknown";
        }
        long hours = Duration.between(publishedAt, now).toHours();
        if (hours <= 24) {
            return "fresh";
        }
        if (hours <= 72) {
            return "recent";
        }
        return "stale";
    }

    static String aggregate(Iterable<SourceItem> items) {
        boolean hasFresh = false;
        boolean hasRecent = false;
        boolean hasStale = false;
        for (SourceItem item : items) {
            if ("fresh".equalsIgnoreCase(item.freshness())) {
                hasFresh = true;
            } else if ("recent".equalsIgnoreCase(item.freshness())) {
                hasRecent = true;
            } else if ("stale".equalsIgnoreCase(item.freshness())) {
                hasStale = true;
            }
        }
        if (hasFresh) {
            return "fresh";
        }
        if (hasRecent) {
            return "recent";
        }
        if (hasStale) {
            return "stale";
        }
        return "verification-needed";
    }
}
