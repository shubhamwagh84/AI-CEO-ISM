package com.aiceo.ism.market;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TechnicalSignalCalculatorTest {

    private IntradaySnapshot snapshot(double currentPrice, double vwap, double ema9, double ema20, double rsi,
            double openingRangeHigh, double openingRangeLow, double relativeVolume) {
        return new IntradaySnapshot(
                "TEST", currentPrice, currentPrice - 2, currentPrice + 5, currentPrice - 5, currentPrice - 3,
                800_000, 300_000, relativeVolume, vwap, ema9, ema20, rsi, 8, openingRangeHigh, openingRangeLow);
    }

    @Test
    void rsi71NoLongerQualifiesAsStrongOrPlainBuySetup() {
        // Previously IntradayDecisionService's own 50-72 RSI band would have gated this into BUY
        // while TechnicalAnalysisAgent's 50-70 band independently disagreed. Both now share this
        // single calculator, so RSI=71 must NOT read as a full BUY/Strong BUY setup here either.
        IntradaySnapshot snapshot = snapshot(1010, 1000, 1005, 995, 71, 0, 0, 1.0);

        TechnicalSignalCalculator.Result result = TechnicalSignalCalculator.evaluate("BUY", snapshot);

        assertThat(result.signal()).isNotIn("Strong BUY Setup", "BUY Setup");
        assertThat(result.score()).isLessThanOrEqualTo(7);
    }

    @Test
    void rsi65WithFullAlignmentIsBuySetup() {
        IntradaySnapshot snapshot = snapshot(1010, 1000, 1005, 995, 65, 0, 0, 1.0);

        TechnicalSignalCalculator.Result result = TechnicalSignalCalculator.evaluate("BUY", snapshot);

        assertThat(result.signal()).isIn("Strong BUY Setup", "BUY Setup");
        assertThat(result.bullishAligned()).isTrue();
    }

    @Test
    void bullishBreakoutAboveOpeningRangeBumpsScoreAndIsNoted() {
        IntradaySnapshot aligned = snapshot(1010, 1000, 1005, 995, 65, 1005, 995, 1.5);

        TechnicalSignalCalculator.Result result = TechnicalSignalCalculator.evaluate("BUY", aligned);

        assertThat(result.orbStatus()).isEqualTo("Bullish Breakout");
        assertThat(result.signal()).isEqualTo("Strong BUY Setup");
        assertThat(result.orbNotes().get(0)).contains("bullish ORB breakout");
    }

    @Test
    void openingRangeNotFormedReportsGracefully() {
        IntradaySnapshot snapshot = snapshot(1010, 1000, 1005, 995, 65, 0, 0, 1.0);

        TechnicalSignalCalculator.Result result = TechnicalSignalCalculator.evaluate("BUY", snapshot);

        assertThat(result.orbStatus()).isEqualTo("Not Formed");
        assertThat(result.orbNotes().get(0)).contains("not fully formed yet");
    }
}
