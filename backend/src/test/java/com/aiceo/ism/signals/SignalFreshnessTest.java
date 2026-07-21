package com.aiceo.ism.signals;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;

class SignalFreshnessTest {
    @Test
    void treatsTwoDayOldNewsAsStaleForIntradayUse() {
        OffsetDateTime now = OffsetDateTime.parse("2026-07-12T20:30:00+05:30");
        OffsetDateTime oldNews = OffsetDateTime.parse("2026-07-10T15:53:00+05:30");

        assertThat(SignalFreshness.fromPublishedAt(oldNews, now)).isEqualTo("stale");
    }

    @Test
    void keepsSameDayNewsFreshAndPreviousDayNewsRecent() {
        OffsetDateTime now = OffsetDateTime.parse("2026-07-12T20:30:00+05:30");

        assertThat(SignalFreshness.fromPublishedAt(now.minusHours(6), now)).isEqualTo("fresh");
        assertThat(SignalFreshness.fromPublishedAt(now.minusHours(30), now)).isEqualTo("recent");
    }
}
