package com.aiceo.ism.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aiceo.ism.stocks.StockCandle;

class IntradayIndicatorCalculatorTest {
    private final IntradayIndicatorCalculator calculator = new IntradayIndicatorCalculator();

    @Test
    void calculatesIntradayIndicatorsFromCandles() {
        OffsetDateTime start = OffsetDateTime.parse("2026-06-20T09:15:00+05:30");
        List<StockCandle> candles = new ArrayList<>();
        for (int index = 0; index < 25; index++) {
            double open = 100 + index;
            double close = open + (index % 3 == 0 ? -0.4 : 0.8);
            candles.add(new StockCandle(
                    start.plusMinutes(index * 5L),
                    open,
                    open + 1.4,
                    open - 0.8,
                    close,
                    10_000 + (index * 250L)
            ));
        }

        IntradayIndicatorSnapshot snapshot = calculator.calculate(candles, 126.5);

        assertThat(snapshot.currentCandleVolume()).isEqualTo(16_000);
        assertThat(snapshot.averageCandleVolume()).isGreaterThan(10_000);
        assertThat(snapshot.relativeVolume()).isGreaterThan(1.0);
        assertThat(snapshot.vwap()).isBetween(100.0, 127.0);
        assertThat(snapshot.ema9()).isGreaterThan(snapshot.ema20());
        assertThat(snapshot.rsi()).isBetween(50.0, 100.0);
    }

    @Test
    void calculatesAtrFromTrueRangeAcrossCandles() {
        OffsetDateTime start = OffsetDateTime.parse("2026-06-20T09:15:00+05:30");
        List<StockCandle> candles = List.of(
                new StockCandle(start, 100, 102, 99, 101, 10_000),
                new StockCandle(start.plusMinutes(5), 101, 103, 100, 102, 10_000),
                new StockCandle(start.plusMinutes(10), 102, 104, 101, 103, 10_000)
        );

        IntradayIndicatorSnapshot snapshot = calculator.calculate(candles, 103);

        assertThat(snapshot.atr()).isEqualTo(3.0);
    }

    @Test
    void degradesAtrGracefullyWithFewCandles() {
        OffsetDateTime start = OffsetDateTime.parse("2026-06-20T09:15:00+05:30");
        List<StockCandle> candles = List.of(
                new StockCandle(start, 100, 100.1, 99.95, 100.02, 10_000)
        );

        IntradayIndicatorSnapshot snapshot = calculator.calculate(candles, 100);

        assertThat(snapshot.atr()).isGreaterThanOrEqualTo(0.6);
    }

    @Test
    void computesOpeningRangeFromFirst15Minutes() {
        OffsetDateTime start = OffsetDateTime.parse("2026-06-20T09:15:00+05:30");
        List<StockCandle> candles = List.of(
                new StockCandle(start, 100, 105, 100, 102, 10_000),
                new StockCandle(start.plusMinutes(5), 102, 103, 99, 101, 10_000),
                new StockCandle(start.plusMinutes(10), 101, 104, 101, 103, 10_000),
                new StockCandle(start.plusMinutes(15), 103, 110, 108, 109, 10_000),
                new StockCandle(start.plusMinutes(45), 109, 120, 115, 118, 10_000)
        );

        IntradayIndicatorSnapshot snapshot = calculator.calculate(candles, 118);

        assertThat(snapshot.openingRangeHigh()).isEqualTo(105.0);
        assertThat(snapshot.openingRangeLow()).isEqualTo(99.0);
    }

    @Test
    void reportsOpeningRangeNotFormedWhenNoCandleFallsInWindow() {
        OffsetDateTime start = OffsetDateTime.parse("2026-06-20T10:00:00+05:30");
        List<StockCandle> candles = List.of(
                new StockCandle(start, 100, 102, 99, 101, 10_000),
                new StockCandle(start.plusMinutes(5), 101, 103, 100, 102, 10_000),
                new StockCandle(start.plusMinutes(10), 102, 104, 101, 103, 10_000)
        );

        IntradayIndicatorSnapshot snapshot = calculator.calculate(candles, 103);

        assertThat(snapshot.openingRangeHigh()).isEqualTo(0.0);
        assertThat(snapshot.openingRangeLow()).isEqualTo(0.0);
    }
}
