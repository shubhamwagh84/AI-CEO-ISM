package com.aiceo.ism.marketmovers;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class PersistentMoverCalculatorTest {
    private static final OffsetDateTime START = OffsetDateTime.of(2026, 9, 17, 9, 15, 0, 0, ZoneOffset.ofHoursMinutes(5, 30));

    @Test
    void qualifiesPersistentGainerFromPricePath() {
        List<MarketMoverObservation> observations = observations("ABC", 100.0, 0.12, 12);

        PersistentMoverItem result = PersistentMoverCalculator.calculate(
                MarketMoverCategory.TOP_GAINERS,
                observations,
                snapshotTimes(12)
        ).get(0);

        assertThat(result.qualified()).isTrue();
        assertThat(result.status()).isEqualTo("STRONG_PERSISTENT_GAINER");
        assertThat(result.movePercent()).isGreaterThan(1.0);
        assertThat(result.directionRate()).isEqualTo(100.0);
    }

    @Test
    void qualifiesAfterFourConsistentObservations() {
        List<MarketMoverObservation> observations = observations("FAST", 100.0, 0.25, 4);

        PersistentMoverItem result = PersistentMoverCalculator.calculate(
                MarketMoverCategory.TOP_GAINERS,
                observations,
                snapshotTimes(4)
        ).get(0);

        assertThat(result.observations()).isEqualTo(4);
        assertThat(result.qualified()).isTrue();
        assertThat(result.status()).isIn("PERSISTENT_GAINER", "STRONG_PERSISTENT_GAINER");
    }

    @Test
    void qualifiesPersistentLoserFromPricePath() {
        List<MarketMoverObservation> observations = observations("XYZ", 250.0, -0.35, 12);

        PersistentMoverItem result = PersistentMoverCalculator.calculate(
                MarketMoverCategory.TOP_LOSERS,
                observations,
                snapshotTimes(12)
        ).get(0);

        assertThat(result.qualified()).isTrue();
        assertThat(result.status()).isEqualTo("STRONG_PERSISTENT_LOSER");
        assertThat(result.movePercent()).isLessThan(-1.0);
        assertThat(result.directionRate()).isEqualTo(100.0);
    }

    @Test
    void marksLateReversalInsteadOfPersistentGainer() {
        double[] prices = {100.0, 100.3, 100.6, 100.9, 101.2, 101.5, 101.8, 102.0, 101.4, 100.8, 100.2, 99.8};
        List<MarketMoverObservation> observations = new ArrayList<>();
        for (int index = 0; index < prices.length; index++) {
            observations.add(observation("REV", prices[index], index));
        }

        PersistentMoverItem result = PersistentMoverCalculator.calculate(
                MarketMoverCategory.TOP_GAINERS,
                observations,
                snapshotTimes(prices.length)
        ).get(0);

        assertThat(result.qualified()).isFalse();
        assertThat(result.status()).isEqualTo("REVERSING");
        assertThat(result.recentMovePercent()).isNegative();
    }

    private static List<MarketMoverObservation> observations(String symbol, double start, double step, int count) {
        List<MarketMoverObservation> observations = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            observations.add(observation(symbol, start + step * index, index));
        }
        return observations;
    }

    private static MarketMoverObservation observation(String symbol, double price, int minute) {
        return new MarketMoverObservation(symbol, symbol + " Limited", 1, price, null, 1000L, START.plusMinutes(minute));
    }

    private static List<OffsetDateTime> snapshotTimes(int count) {
        List<OffsetDateTime> times = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            times.add(START.plusMinutes(index));
        }
        return times;
    }
}
