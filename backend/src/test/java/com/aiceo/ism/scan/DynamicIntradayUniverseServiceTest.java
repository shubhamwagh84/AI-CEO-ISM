package com.aiceo.ism.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;

class DynamicIntradayUniverseServiceTest {
    private final DynamicIntradayUniverseService service = new DynamicIntradayUniverseService(null, null, true, 100, 0.65);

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
                50,
                1.2,
                0,
                0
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
                62,
                1.2,
                0,
                0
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
                38,
                1.2,
                0,
                0
        );

        double buyScore = service.directionalScore(snapshot, -3.5, 3.8, "BUY");
        double sellScore = service.directionalScore(snapshot, -3.5, 3.8, "SELL");

        assertThat(sellScore).isEqualTo(95);
        assertThat(buyScore).isLessThan(sellScore);
    }

    private MarketContext marketContext(String bias) {
        return new MarketContext(
                bias, "Medium", "Buy", 0, 0, 0, "", 0, 0, 0,
                List.of(), List.of(), "live", OffsetDateTime.now());
    }

    @Test
    void skewsTowardBuyOnBullishBias() {
        DynamicIntradayUniverseService.QuotaSplit split = service.quotaSplit(20, marketContext("Bullish"));

        assertThat(split.buyQuota()).isEqualTo(13);
        assertThat(split.sellQuota()).isEqualTo(7);
    }

    @Test
    void skewsTowardSellOnBearishBias() {
        DynamicIntradayUniverseService.QuotaSplit split = service.quotaSplit(20, marketContext("Bearish"));

        assertThat(split.sellQuota()).isEqualTo(13);
        assertThat(split.buyQuota()).isEqualTo(7);
    }

    @Test
    void staysFiftyFiftyOnNeutralBias() {
        DynamicIntradayUniverseService.QuotaSplit split = service.quotaSplit(20, marketContext("Neutral"));

        assertThat(split.buyQuota()).isEqualTo(10);
        assertThat(split.sellQuota()).isEqualTo(10);
    }
}
