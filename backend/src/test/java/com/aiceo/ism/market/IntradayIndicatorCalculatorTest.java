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
}
