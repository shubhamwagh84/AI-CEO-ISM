package com.aiceo.ism.market;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VolumeSignalCalculatorTest {

    private IntradaySnapshot snapshot(long volume, double relativeVolume, double currentPrice) {
        return new IntradaySnapshot(
                "TEST", currentPrice, currentPrice - 2, currentPrice + 5, currentPrice - 5, currentPrice - 3,
                volume, 300_000, relativeVolume, currentPrice - 1, currentPrice + 1, currentPrice - 1, 55, 8, 0, 0);
    }

    @Test
    void combinedScoreIsCappedWhenLiquidityIsVeryWeak() {
        IntradaySnapshot snapshot = snapshot(20_000, 0.5, 100);

        int liquidityScore = VolumeSignalCalculator.liquidityScore(snapshot);
        int combinedScore = VolumeSignalCalculator.combinedScore(snapshot, 2.5, 3.0);

        assertThat(liquidityScore).isLessThanOrEqualTo(3);
        assertThat(combinedScore).isLessThanOrEqualTo(4);
    }

    @Test
    void combinedScorePenalizedWhenRelativeVolumeBelowNormal() {
        IntradaySnapshot lowRelativeVolume = snapshot(1_500_000, 0.5, 500);
        IntradaySnapshot normalRelativeVolume = snapshot(1_500_000, 1.5, 500);

        int lowScore = VolumeSignalCalculator.combinedScore(lowRelativeVolume, 0.2, 1.0);
        int normalScore = VolumeSignalCalculator.combinedScore(normalRelativeVolume, 0.2, 1.0);

        assertThat(lowScore).isLessThan(normalScore);
    }

    @Test
    void highParticipationSignalRequiresStrongScoreAndShockAndRelativeVolume() {
        IntradaySnapshot snapshot = snapshot(2_000_000, 3.5, 500);

        int liquidityScore = VolumeSignalCalculator.liquidityScore(snapshot);
        int shockScore = VolumeSignalCalculator.shockScore(3.5, 2.5, 3.0);
        int combinedScore = VolumeSignalCalculator.combinedScore(snapshot, 2.5, 3.0);
        String signal = VolumeSignalCalculator.signal(combinedScore, liquidityScore, shockScore, 3.5);

        assertThat(signal).isEqualTo("High Participation");
    }
}
