package com.aiceo.ism.scan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.aiceo.ism.market.IntradaySnapshot;

class DynamicIntradayUniverseServiceTest {
    private final DynamicIntradayUniverseService service = new DynamicIntradayUniverseService(null, null, true, 100);

    @Test
    void demotesNoisyVolumeWithoutDirection() {
        IntradaySnapshot snapshot = new IntradaySnapshot(
                "NOISE",
                100.3,
                100,
                101,
                99,
                100,
                800_000,
                200_000,
                4.0,
                100.3,
                100.3,
                100.3,
                50
        );

        double buyScore = service.directionalScore(snapshot, 0.3, 2.0, "BUY");
        double sellScore = service.directionalScore(snapshot, 0.3, 2.0, "SELL");

        assertThat(buyScore).isEqualTo(36);
        assertThat(sellScore).isEqualTo(36);
    }

    @Test
    void promotesCleanBuyTrendWithModerateVolume() {
        IntradaySnapshot snapshot = new IntradaySnapshot(
                "BUYSETUP",
                102.1,
                100,
                102.4,
                100,
                100,
                400_000,
                266_000,
                1.5,
                101.28,
                101.7,
                100.9,
                62
        );

        double buyScore = service.directionalScore(snapshot, 2.1, 2.4, "BUY");
        double sellScore = service.directionalScore(snapshot, 2.1, 2.4, "SELL");

        assertThat(buyScore).isEqualTo(73);
        assertThat(sellScore).isLessThan(buyScore);
    }

    @Test
    void promotesStrongSellBreakdown() {
        IntradaySnapshot snapshot = new IntradaySnapshot(
                "SELLSETUP",
                96.5,
                100,
                100.3,
                96.5,
                100,
                600_000,
                273_000,
                2.2,
                97.7,
                97.2,
                98.1,
                38
        );

        double buyScore = service.directionalScore(snapshot, -3.5, 3.8, "BUY");
        double sellScore = service.directionalScore(snapshot, -3.5, 3.8, "SELL");

        assertThat(sellScore).isEqualTo(95);
        assertThat(buyScore).isLessThan(sellScore);
    }
}
