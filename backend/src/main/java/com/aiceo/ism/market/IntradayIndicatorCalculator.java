package com.aiceo.ism.market;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;

import com.aiceo.ism.stocks.StockCandle;

@Service
public class IntradayIndicatorCalculator {
    private static final int RSI_PERIOD = 14;
    private static final int MIN_CANDLES_FOR_ATR = 3;
    private static final double FALLBACK_ATR_PERCENT_OF_PRICE = 0.006;
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalTime MARKET_OPEN = LocalTime.of(9, 15);
    private static final LocalTime OPENING_RANGE_END = LocalTime.of(9, 30);

    public IntradayIndicatorSnapshot calculate(List<StockCandle> candles, double currentPrice) {
        if (candles == null || candles.isEmpty()) {
            throw new IllegalArgumentException("Candles are required for intraday indicator calculation.");
        }

        List<StockCandle> sortedCandles = candles.stream()
                .sorted(Comparator.comparing(StockCandle::time))
                .toList();
        List<Double> closes = IntStream.range(0, sortedCandles.size())
                .mapToObj(index -> index == sortedCandles.size() - 1 ? currentPrice : sortedCandles.get(index).close())
                .toList();
        StockCandle latestCandle = sortedCandles.get(sortedCandles.size() - 1);
        long currentCandleVolume = Math.max(0, latestCandle.volume());
        long averageCandleVolume = averageVolume(sortedCandles);
        OpeningRange openingRange = openingRange(sortedCandles);

        return new IntradayIndicatorSnapshot(
                currentCandleVolume,
                Math.max(averageCandleVolume, 1),
                round(currentCandleVolume / (double) Math.max(averageCandleVolume, 1)),
                round(vwap(sortedCandles, currentPrice)),
                round(ema(closes, 9)),
                round(ema(closes, 20)),
                round(rsi(closes)),
                round(atr(sortedCandles, currentPrice)),
                round(openingRange.high()),
                round(openingRange.low())
        );
    }

    private double atr(List<StockCandle> sortedCandles, double currentPrice) {
        int candleCount = sortedCandles.size();
        if (candleCount < MIN_CANDLES_FOR_ATR) {
            double todayHigh = sortedCandles.stream().mapToDouble(StockCandle::high).max().orElse(currentPrice);
            double todayLow = sortedCandles.stream().mapToDouble(StockCandle::low).min().orElse(currentPrice);
            double rangeBasedAtr = todayHigh - todayLow;
            double fallbackAtr = currentPrice * FALLBACK_ATR_PERCENT_OF_PRICE;
            return Math.max(rangeBasedAtr, fallbackAtr);
        }
        double sumTrueRange = 0;
        for (int index = 0; index < candleCount; index++) {
            StockCandle candle = sortedCandles.get(index);
            double previousClose = index == 0 ? candle.open() : sortedCandles.get(index - 1).close();
            double trueRange = Math.max(candle.high() - candle.low(),
                    Math.max(Math.abs(candle.high() - previousClose), Math.abs(candle.low() - previousClose)));
            sumTrueRange += trueRange;
        }
        return sumTrueRange / candleCount;
    }

    private OpeningRange openingRange(List<StockCandle> sortedCandles) {
        List<StockCandle> openingCandles = sortedCandles.stream()
                .filter(candle -> {
                    LocalTime localTime = candle.time().atZoneSameInstant(INDIA_ZONE).toLocalTime();
                    return !localTime.isBefore(MARKET_OPEN) && localTime.isBefore(OPENING_RANGE_END);
                })
                .toList();
        if (openingCandles.isEmpty()) {
            return new OpeningRange(0, 0);
        }
        double high = openingCandles.stream().mapToDouble(StockCandle::high).max().orElse(0);
        double low = openingCandles.stream().mapToDouble(StockCandle::low).min().orElse(0);
        return new OpeningRange(high, low);
    }

    private record OpeningRange(double high, double low) {
    }

    private long averageVolume(List<StockCandle> candles) {
        if (candles.size() <= 1) {
            return Math.max(1, candles.get(0).volume());
        }
        int fromIndex = Math.max(0, candles.size() - 21);
        List<StockCandle> comparisonCandles = candles.subList(fromIndex, candles.size() - 1);
        if (comparisonCandles.isEmpty()) {
            return Math.max(1, candles.get(0).volume());
        }
        double average = comparisonCandles.stream()
                .mapToLong(StockCandle::volume)
                .average()
                .orElse(1);
        return Math.max(1, Math.round(average));
    }

    private double vwap(List<StockCandle> candles, double currentPrice) {
        double tradedValue = 0;
        long tradedVolume = 0;
        for (int index = 0; index < candles.size(); index++) {
            StockCandle candle = candles.get(index);
            double close = index == candles.size() - 1 ? currentPrice : candle.close();
            double typicalPrice = (candle.high() + candle.low() + close) / 3;
            tradedValue += typicalPrice * candle.volume();
            tradedVolume += candle.volume();
        }
        if (tradedVolume <= 0) {
            return currentPrice;
        }
        return tradedValue / tradedVolume;
    }

    private double ema(List<Double> closes, int period) {
        if (closes.isEmpty()) {
            return 0;
        }
        double multiplier = 2.0 / (period + 1);
        double ema = closes.get(0);
        for (int index = 1; index < closes.size(); index++) {
            ema = ((closes.get(index) - ema) * multiplier) + ema;
        }
        return ema;
    }

    private double rsi(List<Double> closes) {
        if (closes.size() <= RSI_PERIOD) {
            return 50;
        }

        int start = closes.size() - RSI_PERIOD;
        double gains = 0;
        double losses = 0;
        for (int index = start; index < closes.size(); index++) {
            double change = closes.get(index) - closes.get(index - 1);
            if (change > 0) {
                gains += change;
            } else {
                losses += Math.abs(change);
            }
        }

        if (gains == 0 && losses == 0) {
            return 50;
        }
        if (losses == 0) {
            return 100;
        }
        double relativeStrength = (gains / RSI_PERIOD) / (losses / RSI_PERIOD);
        return 100 - (100 / (1 + relativeStrength));
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
