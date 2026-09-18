import { CandlestickSeries, ColorType, HistogramSeries, LineSeries, LineStyle, createChart, type IChartApi, type LogicalRange, type Time, type UTCTimestamp } from 'lightweight-charts';
import { AlertTriangle, Eye, HelpCircle, ListChecks, PauseCircle, PlayCircle, Plus, RefreshCw, Search, X, XCircle } from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { BullishFormulaPanel } from '../components/BullishFormulaPanel';
import { StatusPill } from '../components/StatusPill';
import type { BestStockTodayItem, BestStocksTodayResponse, OpenPositionItem, OpenPositionRequest, PositionChartCandle, PositionChartResponse, PositionDailyVolumeProfile, StockCandle, StockSearchItem, ZerodhaQuoteResponse } from '../types';

type StatusFilter = 'OPEN' | 'ALL' | 'CLOSED';

const POSITIONS_AUTO_REFRESH_MS = 60000;
const MAX_MANUAL_ENTRY_DRIFT_PERCENT = 2;

function isPositionAutoRefreshWindow(date = new Date()) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: 'Asia/Kolkata',
    weekday: 'short',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(date);
  const value = (type: string) => parts.find((part) => part.type === type)?.value ?? '';
  const weekday = value('weekday');
  if (weekday === 'Sat' || weekday === 'Sun') {
    return false;
  }
  const hour = Number(value('hour'));
  const minute = Number(value('minute'));
  const totalMinutes = hour * 60 + minute;
  return totalMinutes >= 9 * 60 && totalMinutes <= 15 * 60 + 30;
}

function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'medium',
  }).format(new Date(value));
}

function chartTimeToDate(value: Time) {
  if (typeof value === 'number') {
    return new Date(value * 1000);
  }
  if (typeof value === 'string') {
    return new Date(value);
  }
  return new Date(Date.UTC(value.year, value.month - 1, value.day));
}

function formatChartIstTime(value: Time, includeDate = false) {
  const options: Intl.DateTimeFormatOptions = includeDate
    ? {
        timeZone: 'Asia/Kolkata',
        day: '2-digit',
        month: 'short',
        hour: '2-digit',
        minute: '2-digit',
        hour12: false,
      }
    : {
        timeZone: 'Asia/Kolkata',
        hour: '2-digit',
        minute: '2-digit',
        hour12: false,
      };
  return `${new Intl.DateTimeFormat('en-IN', options).format(chartTimeToDate(value))} IST`;
}

function formatMoney(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return `Rs ${value.toFixed(2)}`;
}

function formatSignedMoney(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}Rs ${value.toFixed(2)}`;
}

function formatPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(2)}%`;
}

function formatNumber(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return value.toLocaleString('en-IN');
}

function formatCompactVolume(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const absolute = Math.abs(value);
  if (absolute >= 10000000) {
    return `${(value / 10000000).toFixed(2).replace(/\.?0+$/, '')}Cr`;
  }
  if (absolute >= 100000) {
    return `${(value / 100000).toFixed(2).replace(/\.?0+$/, '')}L`;
  }
  if (absolute >= 1000) {
    return `${(value / 1000).toFixed(1).replace(/\.?0+$/, '')}K`;
  }
  return String(Math.round(value));
}

function formatRatio(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return `${value.toFixed(2)}x`;
}

function formatRatioPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return `${(value * 100).toFixed(0)}%`;
}

function dmaLabel(value?: number | null, distancePercent?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const distance = distancePercent == null || Number.isNaN(distancePercent) ? '' : ` (${formatPercent(distancePercent)})`;
  return `${formatMoney(value)}${distance}`;
}

function formatOpenInterest(value?: number | null) {
  if (value == null || Number.isNaN(value) || value <= 0) {
    return 'Not applicable';
  }
  return formatNumber(value);
}

function formatSignedNumber(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}${formatNumber(value)}`;
}

function oiRangePosition(openInterest?: number | null, dayHigh?: number | null, dayLow?: number | null) {
  if (!openInterest || !dayHigh || !dayLow || openInterest <= 0 || dayHigh <= dayLow) {
    return null;
  }
  return Math.max(0, Math.min(100, ((openInterest - dayLow) / (dayHigh - dayLow)) * 100));
}

function oiReading(openInterest?: number | null, dayHigh?: number | null, dayLow?: number | null) {
  const position = oiRangePosition(openInterest, dayHigh, dayLow);
  if (position == null) {
    return 'Not applicable for equity';
  }
  if (position >= 75) {
    return `Near OI day high (${position.toFixed(0)}%)`;
  }
  if (position <= 25) {
    return `Near OI day low (${position.toFixed(0)}%)`;
  }
  return `Mid OI range (${position.toFixed(0)}%)`;
}

function suggestionTone(value: string) {
  const normalized = value.toUpperCase();
  if (normalized.includes('BOOK') || normalized.includes('TRAIL') || normalized === 'HOLD') {
    return 'buy';
  }
  if (normalized.includes('CUT') || normalized.includes('EXIT')) {
    return 'sell';
  }
  return 'watch';
}

function labelText(value: string) {
  return value.split('_').join(' ');
}

function uniqueItems(items: string[]) {
  return Array.from(new Set(items.filter((item) => item && item.trim())));
}

function rawReviewLogItems(items: string[]) {
  const dashboardPrefixes = [
    'Current price:',
    'Entry price:',
    'P/L:',
    'VWAP:',
    'EMA9:',
    'EMA20:',
    'RSI:',
    'Relative volume:',
    'Previous close:',
    'Net change:',
    'Day change:',
    'Open gap:',
    'Day range position:',
    'Exchange average price:',
    'Computed VWAP vs exchange average gap:',
    'Distance from VWAP:',
    'EMA trend:',
    'Price trend:',
    'ATR:',
    'ADX trend strength:',
    'Volume shock:',
    'Bid/ask spread:',
    'Order book:',
    'Quote freshness:',
  ];
  return uniqueItems(items).filter((item) => !dashboardPrefixes.some((prefix) => item.startsWith(prefix)));
}

function positiveNumber(value: string) {
  const number = Number(value);
  return Number.isFinite(number) && number > 0 ? number : null;
}

function priceDriftPercent(price: number, referencePrice: number) {
  if (!Number.isFinite(price) || !Number.isFinite(referencePrice) || referencePrice <= 0) {
    return 0;
  }
  return Math.abs(price - referencePrice) / referencePrice * 100;
}

type PositionEntryRecommendation = {
  side: 'BUY' | 'SELL' | 'WAIT';
  livePrice: number;
  entryPrice: number;
  entryType: string;
  entryZoneLow: number;
  entryZoneHigh: number;
  triggerPrice: number;
  pullbackPrice: number;
  target1: number;
  target2: number;
  target3: number;
  stopLoss: number;
  confidence: number;
  smartMoney: string;
  candlePattern: PositionEntryCandlePattern;
  candlePatterns: PositionEntryCandlePattern[];
  summary: string;
  reasons: string[];
};

type PositionEntryCandlePattern = {
  name: string;
  bias: 'Bullish' | 'Bearish' | 'Neutral';
  strength: 'Strong' | 'Moderate' | 'Low';
  expectation: string;
  context: string;
};

function ema(values: number[], period: number) {
  if (!values.length) {
    return 0;
  }
  const multiplier = 2 / (period + 1);
  let value = values[0];
  for (const price of values.slice(1)) {
    value = price * multiplier + value * (1 - multiplier);
  }
  return value;
}

function calculateRsi(values: number[], period = 14) {
  if (values.length <= period) {
    return 50;
  }
  let gains = 0;
  let losses = 0;
  const window = values.slice(-period - 1);
  for (let index = 1; index < window.length; index++) {
    const change = window[index] - window[index - 1];
    if (change >= 0) {
      gains += change;
    } else {
      losses += Math.abs(change);
    }
  }
  if (losses === 0) {
    return 80;
  }
  const relativeStrength = gains / losses;
  return 100 - (100 / (1 + relativeStrength));
}

function nearestBelow(levels: number[], price: number) {
  return levels.filter((level) => level > 0 && level < price).sort((left, right) => right - left)[0] ?? null;
}

function nearestAbove(levels: number[], price: number) {
  return levels.filter((level) => level > price).sort((left, right) => left - right)[0] ?? null;
}

function candleTime(value: StockCandle) {
  return new Date(value.time).getTime();
}

function runningVwap(candles: StockCandle[]) {
  let volumeTotal = 0;
  let priceVolumeTotal = 0;
  return candles.map((candle) => {
    const typicalPrice = (candle.high + candle.low + candle.close) / 3;
    volumeTotal += candle.volume;
    priceVolumeTotal += typicalPrice * candle.volume;
    return volumeTotal > 0 ? priceVolumeTotal / volumeTotal : candle.close;
  });
}

function swingLows(candles: StockCandle[]) {
  const levels: number[] = [];
  for (let index = 1; index < candles.length - 1; index++) {
    if (candles[index].low <= candles[index - 1].low && candles[index].low <= candles[index + 1].low) {
      levels.push(candles[index].low);
    }
  }
  return levels;
}

function swingHighs(candles: StockCandle[]) {
  const levels: number[] = [];
  for (let index = 1; index < candles.length - 1; index++) {
    if (candles[index].high >= candles[index - 1].high && candles[index].high >= candles[index + 1].high) {
      levels.push(candles[index].high);
    }
  }
  return levels;
}

function countConsecutive<T>(items: T[], predicate: (item: T, index: number) => boolean) {
  let count = 0;
  for (let index = items.length - 1; index >= 0; index--) {
    if (!predicate(items[index], index)) {
      break;
    }
    count++;
  }
  return count;
}

function countSince<T>(items: T[], predicate: (item: T, index: number) => boolean) {
  return items.reduce((count, item, index) => count + (predicate(item, index) ? 1 : 0), 0);
}

function candleBody(candle: StockCandle) {
  return Math.abs(candle.close - candle.open);
}

function candleRange(candle: StockCandle) {
  return Math.max(0.01, candle.high - candle.low);
}

function candleUpperWick(candle: StockCandle) {
  return candle.high - Math.max(candle.open, candle.close);
}

function candleLowerWick(candle: StockCandle) {
  return Math.min(candle.open, candle.close) - candle.low;
}

function candleMidpoint(candle: StockCandle) {
  return (candle.open + candle.close) / 2;
}

function priceDistancePercent(price: number, referencePrice: number) {
  if (!Number.isFinite(price) || !Number.isFinite(referencePrice) || referencePrice <= 0) {
    return 0;
  }
  return ((price - referencePrice) / referencePrice) * 100;
}

function patternContext(nearSupport: boolean, nearResistance: boolean, aboveVwap: boolean, volumeConfirmed: boolean) {
  return [
    nearSupport ? 'near support' : null,
    nearResistance ? 'near resistance' : null,
    aboveVwap ? 'above VWAP' : 'below VWAP',
    volumeConfirmed ? 'volume confirmed' : 'volume not expanded',
  ].filter(Boolean).join(', ');
}

function patternRank(pattern: PositionEntryCandlePattern) {
  const strength = pattern.strength === 'Strong' ? 30 : pattern.strength === 'Moderate' ? 20 : 10;
  const bias = pattern.bias === 'Neutral' ? 0 : 8;
  const context = pattern.context.includes('volume confirmed') ? 5 : 0;
  return strength + bias + context;
}

function detectEntryCandlePatterns(
  candles: StockCandle[],
  currentPrice: number,
  vwap: number,
  relativeVolume: number,
  support: number | null,
  resistance: number | null,
): PositionEntryCandlePattern[] {
  if (!candles.length) {
    return [];
  }
  const recent = candles.slice(-5);
  const last = recent[recent.length - 1];
  const previous = recent.length >= 2 ? recent[recent.length - 2] : null;
  const thirdLast = recent.length >= 3 ? recent[recent.length - 3] : null;
  const body = candleBody(last);
  const range = candleRange(last);
  const upperWick = candleUpperWick(last);
  const lowerWick = candleLowerWick(last);
  const green = last.close >= last.open;
  const red = !green;
  const smallBody = body / range <= 0.22;
  const strongBody = body / range >= 0.70;
  const recentAverageVolume = recent.reduce((sum, candle) => sum + candle.volume, 0) / Math.max(1, recent.length);
  const volumeConfirmed = relativeVolume >= 1.2 || last.volume >= recentAverageVolume * 1.25;
  const nearSupport = support != null && Math.abs(((currentPrice - support) / Math.max(1, support)) * 100) <= 0.45;
  const nearResistance = resistance != null && Math.abs(((resistance - currentPrice) / Math.max(1, currentPrice)) * 100) <= 0.45;
  const aboveVwap = currentPrice >= vwap;
  const context = patternContext(nearSupport, nearResistance, aboveVwap, volumeConfirmed);
  const patterns: PositionEntryCandlePattern[] = [];

  function add(name: string, bias: PositionEntryCandlePattern['bias'], strength: PositionEntryCandlePattern['strength'], expectation: string) {
    patterns.push({ name, bias, strength, expectation, context });
  }

  if (previous && green && previous.close < previous.open && last.open <= previous.close && last.close >= previous.open) {
    add('Bullish engulfing', 'Bullish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: upside continuation if price holds the engulfing candle low.');
  }
  if (previous && red && previous.close >= previous.open && last.open >= previous.close && last.close <= previous.open) {
    add('Bearish engulfing', 'Bearish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: downside continuation if price stays below the engulfing candle high.');
  }
  if (lowerWick >= body * 2 && upperWick <= body * 0.8 && (nearSupport || !aboveVwap)) {
    add('Hammer / pin-bar support rejection', 'Bullish', nearSupport && volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: bounce only after price closes above the hammer high.');
  }
  if (upperWick >= body * 2 && lowerWick <= body * 0.8 && (nearResistance || aboveVwap)) {
    add('Shooting star / pin-bar resistance rejection', 'Bearish', nearResistance && volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: weakness if price closes below the shooting-star low.');
  }
  if (smallBody) {
    add('Doji / indecision candle', 'Neutral', nearSupport || nearResistance ? 'Moderate' : 'Low', 'Next expectation: wait for doji high/low break with volume.');
  }
  if (strongBody && green && upperWick <= body * 0.25 && lowerWick <= body * 0.25) {
    add('Bullish marubozu', 'Bullish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: continuation while price holds above the candle midpoint.');
  }
  if (strongBody && red && upperWick <= body * 0.25 && lowerWick <= body * 0.25) {
    add('Bearish marubozu', 'Bearish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: continuation while price stays below the candle midpoint.');
  }
  if (previous && last.high <= previous.high && last.low >= previous.low) {
    add('Inside bar compression', 'Neutral', 'Moderate', 'Next expectation: sharp move after inside-bar high or low breaks.');
  }
  if (previous && last.high > previous.high && last.low < previous.low) {
    add('Outside bar expansion', green ? 'Bullish' : 'Bearish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation follows the outside bar close direction if midpoint holds.');
  }
  if (recent.length >= 3 && recent.slice(-3).every((candle) => candle.close > candle.open)) {
    add('Three white soldiers', 'Bullish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: continuation, but protect below the last candle low.');
  }
  if (recent.length >= 3 && recent.slice(-3).every((candle) => candle.close < candle.open)) {
    add('Three black crows', 'Bearish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: continuation, but protect above the last candle high.');
  }
  if (previous && Math.abs(((last.high - previous.high) / Math.max(1, previous.high)) * 100) <= 0.08 && nearResistance) {
    add('Tweezer top', 'Bearish', 'Moderate', 'Next expectation: downside if price loses the recent low.');
  }
  if (previous && Math.abs(((last.low - previous.low) / Math.max(1, previous.low)) * 100) <= 0.08 && nearSupport) {
    add('Tweezer bottom', 'Bullish', 'Moderate', 'Next expectation: upside if price crosses the recent high.');
  }
  if (thirdLast && previous && thirdLast.close < thirdLast.open && candleBody(previous) / candleRange(previous) <= 0.3 && green && last.close > candleMidpoint(thirdLast)) {
    add('Morning star', 'Bullish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: reversal upward if price holds above the star midpoint.');
  }
  if (thirdLast && previous && thirdLast.close > thirdLast.open && candleBody(previous) / candleRange(previous) <= 0.3 && red && last.close < candleMidpoint(thirdLast)) {
    add('Evening star', 'Bearish', volumeConfirmed ? 'Strong' : 'Moderate', 'Next expectation: reversal downward if price stays below the star midpoint.');
  }

  return patterns.sort((left, right) => patternRank(right) - patternRank(left)).slice(0, 5);
}

function buildPositionRecommendation(quote: ZerodhaQuoteResponse, candles: StockCandle[]): PositionEntryRecommendation {
  const usableCandles = candles
    .filter((candle) => candle.close > 0 && candle.high > 0 && candle.low > 0)
    .sort((left, right) => candleTime(left) - candleTime(right));
  const lastCandle = usableCandles[usableCandles.length - 1];
  const currentPrice = quote.lastPrice && quote.lastPrice > 0 ? quote.lastPrice : lastCandle?.close ?? 0;
  if (!currentPrice) {
    throw new Error('Live price and candle close are unavailable for this stock.');
  }

  const closes = usableCandles.map((candle) => candle.close);
  const highs = usableCandles.map((candle) => candle.high).filter((value) => value > 0);
  const lows = usableCandles.map((candle) => candle.low).filter((value) => value > 0);
  const ema9 = ema(closes, 9);
  const ema20 = ema(closes, 20);
  const vwaps = runningVwap(usableCandles);
  const vwap = vwaps[vwaps.length - 1] || quote.averagePrice || currentPrice;
  const firstClose = closes[0] ?? currentPrice;
  const firstCandle = usableCandles[0];
  const moveFromOpen = firstClose ? ((currentPrice - firstClose) / firstClose) * 100 : 0;
  const rsi = calculateRsi(closes);
  const openingRangeCandles = usableCandles.slice(0, Math.min(3, usableCandles.length));
  const openingRangeHigh = Math.max(...openingRangeCandles.map((candle) => candle.high), currentPrice);
  const openingRangeLow = Math.min(...openingRangeCandles.map((candle) => candle.low), currentPrice);
  const openingRangeMidpoint = (openingRangeHigh + openingRangeLow) / 2;
  const dayHigh = Math.max(...highs, quote.high ?? currentPrice);
  const dayLow = Math.min(...lows, quote.low ?? currentPrice);
  const recentCandles = usableCandles.slice(-12);
  const recentHigh = Math.max(...recentCandles.map((candle) => candle.high), currentPrice);
  const recentLow = Math.min(...recentCandles.map((candle) => candle.low), currentPrice);
  const previousVolumeWindow = usableCandles.slice(Math.max(0, usableCandles.length - 24), Math.max(0, usableCandles.length - 12));
  const recentAverageVolume = recentCandles.reduce((sum, candle) => sum + candle.volume, 0) / Math.max(1, recentCandles.length);
  const previousAverageVolume = previousVolumeWindow.reduce((sum, candle) => sum + candle.volume, 0) / Math.max(1, previousVolumeWindow.length);
  const relativeVolume = previousAverageVolume > 0 ? recentAverageVolume / previousAverageVolume : 1;
  const buyQuantity = quote.buyQuantity ?? quote.depthBuy?.reduce((sum, level) => sum + (level.quantity ?? 0), 0) ?? 0;
  const sellQuantity = quote.sellQuantity ?? quote.depthSell?.reduce((sum, level) => sum + (level.quantity ?? 0), 0) ?? 0;
  const depthImbalance = buyQuantity + sellQuantity > 0 ? ((buyQuantity - sellQuantity) / (buyQuantity + sellQuantity)) * 100 : 0;
  const closesAboveVwap = usableCandles.filter((candle, index) => candle.close >= vwaps[index]).length;
  const closesBelowVwap = usableCandles.length - closesAboveVwap;
  const aboveVwapRatio = usableCandles.length ? closesAboveVwap / usableCandles.length : 0.5;
  const recentAboveVwap = recentCandles.filter((candle) => {
    const index = usableCandles.indexOf(candle);
    return candle.close >= vwaps[index];
  }).length;
  const consecutiveAboveVwap = countConsecutive(usableCandles, (candle, index) => candle.close >= vwaps[index]);
  const consecutiveBelowVwap = countConsecutive(usableCandles, (candle, index) => candle.close < vwaps[index]);
  const higherHighCount = recentCandles.slice(1).filter((candle, index) => candle.high > recentCandles[index].high).length;
  const higherLowCount = recentCandles.slice(1).filter((candle, index) => candle.low > recentCandles[index].low).length;
  const lowerHighCount = recentCandles.slice(1).filter((candle, index) => candle.high < recentCandles[index].high).length;
  const lowerLowCount = recentCandles.slice(1).filter((candle, index) => candle.low < recentCandles[index].low).length;
  const lastThree = usableCandles.slice(-3);
  const lastGreenCount = lastThree.filter((candle) => candle.close >= candle.open).length;
  const lastRedCount = lastThree.length - lastGreenCount;
  const brokeOpeningHigh = usableCandles.some((candle) => candle.close > openingRangeHigh);
  const brokeOpeningLow = usableCandles.some((candle) => candle.close < openingRangeLow);
  const failedBreakout = brokeOpeningHigh && currentPrice < openingRangeHigh && lastRedCount >= 2;
  const failedBreakdown = brokeOpeningLow && currentPrice > openingRangeLow && lastGreenCount >= 2;
  const dayHighMadeInOpeningRange = openingRangeCandles.some((candle) => Math.abs(candle.high - dayHigh) <= Math.max(0.05, dayHigh * 0.001));
  const openingImpulsePercent = firstCandle ? priceDistancePercent(openingRangeHigh, firstCandle.open) : 0;
  const currentFromOpeningHighPercent = priceDistancePercent(currentPrice, openingRangeHigh);
  const currentFromDayHighPercent = priceDistancePercent(currentPrice, dayHigh);
  const lateEnoughForFullDayRead = usableCandles.length >= 12;
  const recentAboveOpeningHighCount = countSince(recentCandles, (candle) => candle.close > openingRangeHigh);
  const recentAboveVwapRatio = recentCandles.length ? recentAboveVwap / recentCandles.length : 0;
  const recentLowerStructure = lowerHighCount + lowerLowCount >= higherHighCount + higherLowCount + 2;
  const openingDriveRejection = lateEnoughForFullDayRead
    && dayHighMadeInOpeningRange
    && openingImpulsePercent >= 1.2
    && currentPrice < openingRangeHigh
    && recentAboveOpeningHighCount === 0
    && (recentLowerStructure || recentAboveVwapRatio < 0.55 || currentPrice < vwap);
  const exhaustionFadeRisk = openingDriveRejection
    && currentFromDayHighPercent <= -0.45
    && currentPrice < Math.max(vwap, openingRangeMidpoint);
  const supportLevels = [...swingLows(usableCandles), dayLow, openingRangeLow, vwap, ema20];
  const resistanceLevels = [...swingHighs(usableCandles), dayHigh, openingRangeHigh, vwap, ema20];
  const support = nearestBelow(supportLevels, currentPrice);
  const resistance = nearestAbove(resistanceLevels, currentPrice);
  const candlePatterns = detectEntryCandlePatterns(usableCandles, currentPrice, vwap, relativeVolume, support, resistance);
  const candlePattern = candlePatterns[0] ?? {
    name: 'No clear pattern',
    bias: 'Neutral' as const,
    strength: 'Low' as const,
    expectation: 'Next expectation: wait for a clean candle close above/below the current range.',
    context: 'recent candles are mixed',
  };
  const extendedFromVwapPercent = Math.abs(((currentPrice - vwap) / Math.max(1, vwap)) * 100);
  const rangePosition = dayHigh > dayLow ? ((currentPrice - dayLow) / (dayHigh - dayLow)) * 100 : 50;

  let buyScore = 50;
  let sellScore = 50;
  const reasons: string[] = [];

  if (aboveVwapRatio >= 0.6 && consecutiveAboveVwap >= 2) {
    buyScore += 14;
    sellScore -= 10;
    reasons.push(`Whole-day VWAP read: ${closesAboveVwap}/${usableCandles.length} candles closed above running VWAP and latest candles still hold above it.`);
  } else if (aboveVwapRatio <= 0.4 && consecutiveBelowVwap >= 2) {
    sellScore += 14;
    buyScore -= 10;
    reasons.push(`Whole-day VWAP read: ${closesBelowVwap}/${usableCandles.length} candles closed below running VWAP and latest candles remain below it.`);
  } else {
    buyScore -= 4;
    sellScore -= 4;
    reasons.push('VWAP behavior is mixed across the day, so conviction is lower.');
  }
  if (ema9 >= ema20) {
    buyScore += 12;
    sellScore -= 8;
    reasons.push('EMA 9 is above EMA 20 on the full-day candle set.');
  } else {
    sellScore += 12;
    buyScore -= 8;
    reasons.push('EMA 9 is below EMA 20 on the full-day candle set.');
  }
  if (higherHighCount + higherLowCount >= lowerHighCount + lowerLowCount + 3) {
    buyScore += 12;
    sellScore -= 8;
    reasons.push('Recent candle structure is making more higher highs / higher lows.');
  } else if (lowerHighCount + lowerLowCount >= higherHighCount + higherLowCount + 3) {
    sellScore += 12;
    buyScore -= 8;
    reasons.push('Recent candle structure is making more lower highs / lower lows.');
  } else {
    buyScore -= 5;
    sellScore -= 5;
    reasons.push('Recent candles are choppy, without a clean higher-high/lower-low sequence.');
  }
  if (currentPrice > openingRangeHigh && recentAboveVwap >= Math.ceil(recentCandles.length * 0.6)) {
    buyScore += 10;
    reasons.push('Price is above opening range high with recent VWAP support.');
  } else if (currentPrice < openingRangeLow && recentAboveVwap <= Math.floor(recentCandles.length * 0.4)) {
    sellScore += 10;
    reasons.push('Price is below opening range low with recent VWAP rejection.');
  } else if (failedBreakout) {
    sellScore += 12;
    buyScore -= 10;
    reasons.push('Failed breakout: price broke the opening high earlier but fell back below it.');
  } else if (failedBreakdown) {
    buyScore += 12;
    sellScore -= 10;
    reasons.push('Failed breakdown: price broke the opening low earlier but reclaimed it.');
  }
  if (openingDriveRejection) {
    sellScore += exhaustionFadeRisk ? 24 : 18;
    buyScore -= exhaustionFadeRisk ? 28 : 22;
    reasons.push(`Opening-drive rejection: day high was formed inside the opening range after a ${openingImpulsePercent.toFixed(2)}% opening impulse, and recent candles did not reclaim that high.`);
    reasons.push(`Current price is ${Math.abs(currentFromOpeningHighPercent).toFixed(2)}% below the opening range high and ${Math.abs(currentFromDayHighPercent).toFixed(2)}% below the day high.`);
  }
  if (lateEnoughForFullDayRead && dayHighMadeInOpeningRange && currentPrice < openingRangeHigh && recentAboveOpeningHighCount === 0) {
    buyScore -= 12;
    reasons.push('Top-trader guardrail: no BUY under an unreclaimed opening high; wait for a close above that level with VWAP and volume confirmation.');
  }
  if (lateEnoughForFullDayRead && currentPrice < vwap && recentAboveVwapRatio < 0.5) {
    sellScore += 8;
    buyScore -= 10;
    reasons.push(`VWAP acceptance is weak: only ${(recentAboveVwapRatio * 100).toFixed(0)}% of recent candles closed above VWAP.`);
  }
  if (moveFromOpen >= 0.4) {
    buyScore += 6;
    reasons.push(`Full-day move is positive at ${moveFromOpen.toFixed(2)}%.`);
  } else if (moveFromOpen <= -0.4) {
    sellScore += 6;
    reasons.push(`Full-day move is negative at ${moveFromOpen.toFixed(2)}%.`);
  } else {
    reasons.push(`Full-day move is flat at ${moveFromOpen.toFixed(2)}%, so entry needs confirmation.`);
  }
  if (relativeVolume >= 1.25) {
    buyScore += 6;
    sellScore += 6;
    reasons.push(`Latest candle block has ${relativeVolume.toFixed(2)}x volume versus the previous block.`);
  } else if (relativeVolume < 0.75) {
    buyScore -= 5;
    sellScore -= 5;
    reasons.push(`Latest candle block volume is weak at ${relativeVolume.toFixed(2)}x.`);
  }
  if (depthImbalance > 10) {
    buyScore += 10;
    sellScore -= 6;
    reasons.push(`Smart money read: visible buyer depth is stronger by ${depthImbalanceLabel(depthImbalance)}.`);
  } else if (depthImbalance < -10) {
    sellScore += 10;
    buyScore -= 6;
    reasons.push(`Smart money read: visible seller depth is stronger by ${depthImbalanceLabel(depthImbalance)}.`);
  } else {
    reasons.push('Smart money read: order-book depth is balanced, so size confirmation is moderate.');
  }
  if (rsi > 72) {
    buyScore -= 8;
    reasons.push('RSI is hot, so BUY entries need tighter risk.');
  }
  if (rsi < 28) {
    sellScore -= 8;
    reasons.push('RSI is stretched down, so SELL entries need tighter risk.');
  }
  if (candlePattern.bias === 'Bullish') {
    const score = candlePattern.strength === 'Strong' ? 12 : candlePattern.strength === 'Moderate' ? 8 : 4;
    buyScore += score;
    sellScore -= Math.round(score * 0.7);
    reasons.push(`Candle Pattern Intelligence: ${candlePattern.name}. ${candlePattern.expectation}`);
  } else if (candlePattern.bias === 'Bearish') {
    const score = candlePattern.strength === 'Strong' ? 12 : candlePattern.strength === 'Moderate' ? 8 : 4;
    sellScore += score;
    buyScore -= Math.round(score * 0.7);
    reasons.push(`Candle Pattern Intelligence: ${candlePattern.name}. ${candlePattern.expectation}`);
  } else {
    reasons.push(`Candle Pattern Intelligence: ${candlePattern.name}. ${candlePattern.expectation}`);
  }
  reasons.push(`Distance from VWAP is ${extendedFromVwapPercent.toFixed(2)}%; noted for entry planning only.`);

  let side: 'BUY' | 'SELL' | 'WAIT' = buyScore >= sellScore ? 'BUY' : 'SELL';
  const scoreEdge = Math.abs(buyScore - sellScore);
  let confidence = Math.max(35, Math.min(92, Math.round(side === 'BUY' ? buyScore : sellScore)));
  if (side === 'BUY' && openingDriveRejection) {
    side = exhaustionFadeRisk ? 'SELL' : 'WAIT';
    confidence = exhaustionFadeRisk ? Math.max(68, Math.min(88, Math.round(sellScore))) : Math.min(confidence, 72);
    reasons.push('Final decision blocked BUY because opening-drive rejection is stronger than the bullish candle score.');
  }
  if (scoreEdge < 8 || confidence < 58) {
    side = 'WAIT';
    confidence = Math.max(35, Math.min(72, Math.round(Math.max(buyScore, sellScore))));
    reasons.push('Final decision is WAIT because trend, VWAP, candle pressure, volume, and depth are not aligned enough.');
  }
  const rangeRisk = Math.max(currentPrice * 0.006, (dayHigh - dayLow) * 0.18, currentPrice * 0.003);
  const entryBuffer = Math.max(currentPrice * 0.0015, rangeRisk * 0.12);
  let stopLoss: number;
  let target1: number;
  let entryType: string;
  let triggerPrice: number;
  let pullbackPrice: number;

  if (side === 'BUY') {
    stopLoss = Math.min(currentPrice - rangeRisk, support ?? currentPrice - rangeRisk);
    target1 = Math.max(currentPrice + rangeRisk * 1.5, resistance ?? currentPrice + rangeRisk * 1.5);
    if (currentPrice > openingRangeHigh || failedBreakdown) {
      entryType = failedBreakdown ? 'Failed breakdown reclaim entry' : 'Breakout entry';
      triggerPrice = Math.max(currentPrice, openingRangeHigh + entryBuffer);
      pullbackPrice = Math.max(stopLoss + entryBuffer, support ?? Math.min(vwap, ema20));
    } else if (Math.abs(((currentPrice - vwap) / Math.max(1, vwap)) * 100) <= 0.3) {
      entryType = 'VWAP reclaim entry';
      triggerPrice = Math.max(currentPrice, vwap + entryBuffer);
      pullbackPrice = Math.max(stopLoss + entryBuffer, vwap - entryBuffer);
    } else {
      entryType = 'Support bounce entry';
      triggerPrice = Math.max(currentPrice, recentHigh + entryBuffer);
      pullbackPrice = Math.max(stopLoss + entryBuffer, support ?? vwap);
    }
  } else if (side === 'SELL') {
    stopLoss = Math.max(currentPrice + rangeRisk, resistance ?? currentPrice + rangeRisk);
    target1 = Math.min(currentPrice - rangeRisk * 1.5, support ?? currentPrice - rangeRisk * 1.5);
    if (currentPrice < openingRangeLow || failedBreakout) {
      entryType = failedBreakout ? 'Failed breakout rejection entry' : 'Breakdown entry';
      triggerPrice = Math.min(currentPrice, openingRangeLow - entryBuffer);
      pullbackPrice = Math.min(stopLoss - entryBuffer, resistance ?? Math.max(vwap, ema20));
    } else if (Math.abs(((currentPrice - vwap) / Math.max(1, vwap)) * 100) <= 0.3) {
      entryType = 'VWAP rejection entry';
      triggerPrice = Math.min(currentPrice, vwap - entryBuffer);
      pullbackPrice = Math.min(stopLoss - entryBuffer, vwap + entryBuffer);
    } else {
      entryType = 'Resistance rejection entry';
      triggerPrice = Math.min(currentPrice, recentLow - entryBuffer);
      pullbackPrice = Math.min(stopLoss - entryBuffer, resistance ?? vwap);
    }
  } else if (buyScore >= sellScore) {
    stopLoss = support ?? currentPrice - rangeRisk;
    target1 = resistance ?? currentPrice + rangeRisk * 1.5;
    entryType = 'Conditional BUY confirmation';
    triggerPrice = Math.max(currentPrice, Math.max(openingRangeHigh, recentHigh) + entryBuffer);
    pullbackPrice = support ?? Math.min(vwap, ema20);
  } else {
    stopLoss = resistance ?? currentPrice + rangeRisk;
    target1 = support ?? currentPrice - rangeRisk * 1.5;
    entryType = 'Conditional SELL confirmation';
    triggerPrice = Math.min(currentPrice, Math.min(openingRangeLow, recentLow) - entryBuffer);
    pullbackPrice = resistance ?? Math.max(vwap, ema20);
  }

  const entryZoneLow = Math.min(currentPrice, triggerPrice, pullbackPrice);
  const entryZoneHigh = Math.max(currentPrice, triggerPrice, pullbackPrice);
  const entryDriftPercent = priceDriftPercent(triggerPrice, currentPrice);
  if (side !== 'WAIT' && entryDriftPercent > MAX_MANUAL_ENTRY_DRIFT_PERCENT) {
    side = 'WAIT';
    confidence = Math.min(confidence, 72);
    reasons.push(`Planned entry is ${entryDriftPercent.toFixed(2)}% from live price, above the ${MAX_MANUAL_ENTRY_DRIFT_PERCENT.toFixed(1)}% execution guardrail.`);
    reasons.push('Add position only after price reaches the trigger zone or rerun analysis near the live price.');
  }
  const upsidePlan = side === 'BUY' || (side === 'WAIT' && buyScore >= sellScore);
  if (upsidePlan && target1 <= triggerPrice) {
    target1 = triggerPrice + rangeRisk * 1.5;
  }
  if (!upsidePlan && target1 >= triggerPrice) {
    target1 = triggerPrice - rangeRisk * 1.5;
  }
  const rewardDistance = Math.abs(target1 - triggerPrice);
  const target2 = upsidePlan ? triggerPrice + rewardDistance * 1.65 : triggerPrice - rewardDistance * 1.65;
  const target3 = upsidePlan ? triggerPrice + rewardDistance * 2.35 : triggerPrice - rewardDistance * 2.35;
  const smartMoney = depthImbalance > 10
    ? 'Buyer depth stronger'
    : depthImbalance < -10
      ? 'Seller depth stronger'
      : 'Balanced depth';

  return {
    side,
    livePrice: roundPrice(currentPrice),
    entryPrice: roundPrice(triggerPrice),
    entryType,
    entryZoneLow: roundPrice(entryZoneLow),
    entryZoneHigh: roundPrice(entryZoneHigh),
    triggerPrice: roundPrice(triggerPrice),
    pullbackPrice: roundPrice(pullbackPrice),
    target1: roundPrice(target1),
    target2: roundPrice(target2),
    target3: roundPrice(target3),
    stopLoss: roundPrice(stopLoss),
    confidence,
    smartMoney,
    candlePattern,
    candlePatterns,
    summary: side === 'WAIT'
      ? `WAIT: preferred bias is ${buyScore >= sellScore ? 'BUY' : 'SELL'}, but enter only after the trigger confirms. Setup type: ${entryType}.`
      : `${side} setup preferred. Use ${entryType.toLowerCase()} with candle-close confirmation, volume, VWAP, and smart-money depth. Range position ${rangePosition.toFixed(0)}%.`,
    reasons,
  };
}

function depthImbalanceLabel(value: number) {
  return `${Math.abs(value).toFixed(0)}%`;
}

function roundPrice(value: number) {
  return Number(value.toFixed(2));
}

function target3ForPosition(position: OpenPositionItem) {
  const firstTargetDistance = Math.abs(position.target1 - position.entryPrice);
  if (!Number.isFinite(firstTargetDistance) || firstTargetDistance <= 0) {
    return null;
  }
  return position.side === 'BUY'
    ? roundPrice(position.entryPrice + firstTargetDistance * 2.35)
    : roundPrice(position.entryPrice - firstTargetDistance * 2.35);
}

export function PositionsPage() {
  const [positions, setPositions] = useState<OpenPositionItem[]>([]);
  const [filter, setFilter] = useState<StatusFilter>('OPEN');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [checkingNow, setCheckingNow] = useState(false);
  const [error, setError] = useState('');
  const [selectedPosition, setSelectedPosition] = useState<OpenPositionItem | null>(null);
  const [closingId, setClosingId] = useState<number | null>(null);
  const [addModalOpen, setAddModalOpen] = useState(false);
  const [autoRefreshEnabled, setAutoRefreshEnabled] = useState(() => isPositionAutoRefreshWindow());
  const [dismissedUrgentKeys, setDismissedUrgentKeys] = useState<string[]>([]);
  const [bestStocksOpen, setBestStocksOpen] = useState(false);
  const [bestStocks, setBestStocks] = useState<BestStocksTodayResponse | null>(null);
  const [bestStocksLoading, setBestStocksLoading] = useState(false);
  const [bestStocksError, setBestStocksError] = useState('');

  useEffect(() => {
    let cancelled = false;
    let timer: number | undefined;

    async function load(scheduleNext = false) {
      try {
        const nextPositions = await api.positions(filter);
        if (!cancelled) {
          setPositions(nextPositions);
        }
      } catch (loadError) {
        if (!cancelled) {
          setError(loadError instanceof Error ? loadError.message : 'Unable to load open positions.');
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
          setRefreshing(false);
          if (scheduleNext && autoRefreshEnabled && isPositionAutoRefreshWindow()) {
            timer = window.setTimeout(() => {
              setRefreshing(true);
              load(true);
            }, POSITIONS_AUTO_REFRESH_MS);
          }
        }
      }
    }

    load(autoRefreshEnabled);

    return () => {
      cancelled = true;
      if (timer) {
        window.clearTimeout(timer);
      }
    };
  }, [filter, autoRefreshEnabled]);

  useEffect(() => {
    if (!selectedPosition) {
      return;
    }
    const latest = positions.find((position) => position.id === selectedPosition.id);
    if (latest) {
      setSelectedPosition(latest);
    }
  }, [positions, selectedPosition]);

  const filtered = useMemo(() => positions, [positions]);
  const latestReviewedAt = useMemo(() => {
    const reviewedTimes = positions
      .map((position) => position.lastReviewedAt)
      .filter((value): value is string => Boolean(value))
      .map((value) => new Date(value).getTime())
      .filter((value) => Number.isFinite(value));
    if (!reviewedTimes.length) {
      return null;
    }
    return new Date(Math.max(...reviewedTimes)).toISOString();
  }, [positions]);
  const nextReviewAt = useMemo(() => {
    const nextTimes = positions
      .map((position) => position.nextReviewAt)
      .filter((value): value is string => Boolean(value))
      .map((value) => new Date(value).getTime())
      .filter((value) => Number.isFinite(value));
    if (!nextTimes.length) {
      return null;
    }
    return new Date(Math.min(...nextTimes)).toISOString();
  }, [positions]);
  const urgentPosition = useMemo(() => positions
    .filter(isUrgentExitPosition)
    .find((position) => !dismissedUrgentKeys.includes(urgentExitKey(position))) ?? null,
  [positions, dismissedUrgentKeys]);

  async function refresh() {
    setRefreshing(true);
    setError('');
    try {
      setPositions(await api.positions(filter));
    } catch (refreshError) {
      setError(refreshError instanceof Error ? refreshError.message : 'Unable to refresh positions.');
    } finally {
      setRefreshing(false);
    }
  }

  async function reviewNow() {
    setCheckingNow(true);
    setError('');
    try {
      await api.reviewPositionsNow();
      setPositions(await api.positions(filter));
    } catch (reviewError) {
      setError(reviewError instanceof Error ? reviewError.message : 'Unable to run a manual review.');
    } finally {
      setCheckingNow(false);
    }
  }

  async function openBestStocksToday() {
    setBestStocksOpen(true);
    setBestStocksLoading(true);
    setBestStocksError('');
    try {
      setBestStocks(await api.bestStocksToday());
    } catch (loadError) {
      setBestStocksError(loadError instanceof Error ? loadError.message : 'Unable to load best stocks today.');
    } finally {
      setBestStocksLoading(false);
    }
  }

  async function closePosition(position: OpenPositionItem) {
    setClosingId(position.id);
    setError('');
    try {
      const updated = await api.closePosition(position.id);
      if (selectedPosition?.id === updated.id) {
        setSelectedPosition(updated);
      }
      await refresh();
    } catch (closeError) {
      setError(closeError instanceof Error ? closeError.message : 'Unable to close the position.');
    } finally {
      setClosingId(null);
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Position Management</p>
          <h1>Open positions</h1>
          <p className="page-subtitle">Track live positions, refresh saved prices, and run an immediate Zerodha review when needed.</p>
        </div>
      </div>

      <div className="positions-toolbar">
        <div className="positions-review-meta">
          <span className={autoRefreshEnabled ? 'positions-live-dot running' : 'positions-live-dot'} />
          <div>
            <strong>Auto refresh {autoRefreshEnabled ? '1 min market window' : 'stopped'}</strong>
            <small>9:00 AM-3:30 PM IST / Last review {formatDateTime(latestReviewedAt)} / Next {formatDateTime(nextReviewAt)}</small>
          </div>
        </div>
        <div className="positions-toolbar-actions">
          <button className="secondary-button" onClick={refresh} disabled={refreshing}>
            <RefreshCw size={18} />
            {refreshing ? 'Refreshing' : 'Refresh'}
          </button>
          <button
            className={autoRefreshEnabled ? 'secondary-button auto-refresh-on' : 'secondary-button'}
            onClick={() => setAutoRefreshEnabled((enabled) => !enabled)}
            aria-pressed={autoRefreshEnabled}
          >
            {autoRefreshEnabled ? <PauseCircle size={18} /> : <PlayCircle size={18} />}
            {autoRefreshEnabled ? 'Stop auto' : 'Start auto'}
          </button>
          <button className="secondary-button" onClick={reviewNow} disabled={checkingNow}>
            <RefreshCw size={18} />
            {checkingNow ? 'Checking' : 'Check now'}
          </button>
          <button className="secondary-button" onClick={openBestStocksToday} disabled={bestStocksLoading}>
            <ListChecks size={18} />
            {bestStocksLoading ? 'Loading' : 'Best stocks today'}
          </button>
          <button className="primary-button" onClick={() => setAddModalOpen(true)}>
            <Plus size={18} />
            Add Position
          </button>
        </div>
      </div>

      {error ? <div className="inline-error"><span>{error}</span></div> : null}

      {urgentPosition ? (
        <UrgentExitModal
          position={urgentPosition}
          onView={() => setSelectedPosition(urgentPosition)}
          onDismiss={() => setDismissedUrgentKeys((keys) => [...keys, urgentExitKey(urgentPosition)])}
        />
      ) : null}

      <div className="filter-bar">
        {(['OPEN', 'ALL', 'CLOSED'] as StatusFilter[]).map((item) => (
          <button key={item} className={filter === item ? 'filter active' : 'filter'} onClick={() => setFilter(item)}>
            {item}
          </button>
        ))}
      </div>

      {loading ? (
        <div className="empty-state">
          <h2>Loading positions</h2>
          <p>Checking whether any active trades are being tracked already.</p>
        </div>
      ) : filtered.length ? (
        <div className="table-wrap positions-table-wrap">
          <table className="positions-table">
            <thead>
              <tr>
                <th>Stock</th>
                <th>Side</th>
                <th>Entry</th>
                <th>Current</th>
                <th>P/L</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((position) => (
                <tr key={position.id}>
                  <td>
                    <strong>{position.symbol}</strong>
                    <small>{position.companyName}</small>
                  </td>
                  <td>
                    <StatusPill label={position.side} tone={position.side === 'BUY' ? 'buy' : 'sell'} />
                  </td>
                  <td>{formatMoney(position.entryPrice)}</td>
                  <td>{formatMoney(position.currentPrice)}</td>
                  <td>{formatPercent(position.pnlPercent)}</td>
                  <td className="position-action-cell">
                    <button className="icon-action" aria-label={`View ${position.symbol}`} onClick={() => setSelectedPosition(position)}>
                      <Eye size={17} />
                    </button>
                    {position.status === 'OPEN' ? (
                      <button
                        className="icon-action danger-action"
                        aria-label={`Close ${position.symbol}`}
                        title="Close position"
                        onClick={() => closePosition(position)}
                        disabled={closingId === position.id}
                      >
                        <XCircle size={17} />
                      </button>
                    ) : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="empty-state">
          <h2>No positions yet</h2>
          <p>Open a trade from Opportunities or add a stock manually to start live monitoring.</p>
        </div>
      )}

      {addModalOpen ? (
        <AddPositionModal
          onClose={() => setAddModalOpen(false)}
          onCreated={async (position) => {
            setAddModalOpen(false);
            setSelectedPosition(position);
            await refresh();
          }}
        />
      ) : null}

      {selectedPosition ? (
        <PositionDetailModal
          position={selectedPosition}
          onClose={() => setSelectedPosition(null)}
          onClosePosition={() => closePosition(selectedPosition)}
          closing={closingId === selectedPosition.id}
        />
      ) : null}

      {bestStocksOpen ? (
        <BestStocksTodayModal
          data={bestStocks}
          loading={bestStocksLoading}
          error={bestStocksError}
          onRefresh={openBestStocksToday}
          onClose={() => setBestStocksOpen(false)}
        />
      ) : null}
    </section>
  );
}

function BestStocksTodayModal({
  data,
  loading,
  error,
  onRefresh,
  onClose,
}: {
  data: BestStocksTodayResponse | null;
  loading: boolean;
  error: string;
  onRefresh: () => void;
  onClose: () => void;
}) {
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal best-stocks-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">15 minute trend history</p>
            <h2>Best stocks today</h2>
            <p>{data?.summary ?? 'Ranks stocks from today market-mover snapshots and saved market lists.'}</p>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="detail-grid">
          <DetailMetric label="Trading day" value={data?.tradingDay ?? '-'} />
          <DetailMetric label="Snapshots" value={data ? String(data.snapshotCount) : '-'} />
          <DetailMetric label="Stocks" value={data ? String(data.stockCount) : '-'} />
          <DetailMetric label="Latest refresh" value={formatDateTime(data?.latestSnapshotAt)} />
        </div>

        <div className="modal-status-row">
          <span>Top Gainer +11</span>
          <span>Top Loser +11</span>
          <span>OI Increase +20</span>
          <span>F&O +10</span>
          <span>Nifty500 +10</span>
        </div>

        {error ? <div className="inline-error"><span>{error}</span></div> : null}

        {loading ? (
          <div className="empty-state compact-empty-state">
            <h2>Loading best stocks</h2>
            <p>Checking today saved trend snapshots.</p>
          </div>
        ) : data?.rows.length ? (
          <div className="table-wrap best-stocks-table-wrap">
            <table className="best-stocks-table">
              <thead>
                <tr>
                  <th>Rank</th>
                  <th>Stock</th>
                  <th>Bias</th>
                  <th>Score</th>
                  <th>Sorted-list position</th>
                  <th>Coming from</th>
                  <th>Seen</th>
                </tr>
              </thead>
              <tbody>
                {data.rows.map((item) => (
                  <BestStockTodayRow key={item.symbol} item={item} />
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="empty-state compact-empty-state">
            <h2>No history yet</h2>
            <p>Open Market Movers and run Refresh once. After that every 15 minute refresh will add a snapshot for today.</p>
          </div>
        )}

        <div className="modal-footer sticky-footer">
          <button className="secondary-button" onClick={onRefresh} disabled={loading}>
            <RefreshCw size={18} />
            {loading ? 'Refreshing' : 'Refresh list'}
          </button>
          <button className="primary-button" onClick={onClose}>Done</button>
        </div>
      </div>
    </div>
  );
}

function BestStockTodayRow({ item }: { item: BestStockTodayItem }) {
  const sourceLabels = item.sources.map((source) => source.rank ? `${source.label} #${source.rank}` : source.label);
  return (
    <tr>
      <td>
        <strong>#{item.rank}</strong>
      </td>
      <td>
        <strong>{item.symbol}</strong>
        <small>{item.companyName}</small>
      </td>
      <td>
        <StatusPill label={item.bias} tone={item.bias === 'BUY' ? 'buy' : item.bias === 'SELL' ? 'sell' : 'watch'} />
      </td>
      <td>
        <span className="best-score">{item.score}</span>
      </td>
      <td>
        <div className="best-rank-stack">
          <span>Vol shock {rankText(item.volumeShockerRank)}</span>
          <span>Top volume {rankText(item.topVolumeRank)}</span>
          <span>{item.topGainerRank ? `Gainer #${item.topGainerRank}` : item.topLoserRank ? `Loser #${item.topLoserRank}` : 'Mover -'}</span>
        </div>
      </td>
      <td>
        <div className="best-source-tags">
          {sourceLabels.map((label) => <span key={label}>{label}</span>)}
        </div>
      </td>
      <td>
        <strong>{item.seenCount}x</strong>
        <small>{formatDateTime(item.lastSeenAt)}</small>
      </td>
    </tr>
  );
}

function rankText(value?: number | null) {
  return value == null || value <= 0 ? '-' : `#${value}`;
}

function urgentExitKey(position: OpenPositionItem) {
  return `${position.id}:${position.lastReviewedAt ?? position.reviewCount}:${position.suggestionAction}:${position.suggestionSummary}`;
}

function isUrgentExitPosition(position: OpenPositionItem) {
  if (position.status !== 'OPEN') {
    return false;
  }
  const action = position.suggestionAction.toUpperCase();
  const text = [
    position.suggestionSummary,
    ...position.reviewWarnings,
    ...position.reviewEvidence,
  ].join(' ').toUpperCase();
  return action === 'EXIT' || action === 'CUT_LOSS' || text.includes('URGENT EXIT');
}

function urgentExitMessage(position: OpenPositionItem) {
  const directWarning = position.reviewWarnings.find((warning) => warning.toUpperCase().includes('URGENT EXIT'));
  if (directWarning) {
    return directWarning.replace(/^URGENT EXIT:\s*/i, '');
  }
  return 'The 1-minute risk engine is warning that this position has broken its active trade structure.';
}

function aggregateChartCandles(candles: PositionChartCandle[]) {
  if (!candles.length) {
    return null;
  }
  return {
    time: candles[0].time,
    open: candles[0].open,
    high: Math.max(...candles.map((candle) => candle.high)),
    low: Math.min(...candles.map((candle) => candle.low)),
    close: candles[candles.length - 1].close,
    volume: candles.reduce((sum, candle) => sum + candle.volume, 0),
  };
}

function chartCandleBody(candle: PositionChartCandle) {
  return Math.abs(candle.close - candle.open);
}

function chartCandleRange(candle: PositionChartCandle) {
  return Math.max(0.01, candle.high - candle.low);
}

function patternMoveText(bias: 'Bullish' | 'Bearish' | 'Neutral', timeframe: string, candle: PositionChartCandle, chart: PositionChartResponse) {
  const current = chart.currentPrice ?? candle.close;
  if (bias === 'Bullish') {
    const resistance = chart.analysis.resistanceLevels[0]?.price ?? Math.max(candle.high, chart.analysis.vwap);
    return `${timeframe}: bullish pressure. Price may try ${formatMoney(current)} -> ${formatMoney(resistance)}; weak if it closes below ${formatMoney(candle.low)}.`;
  }
  if (bias === 'Bearish') {
    const support = chart.analysis.supportLevels[0]?.price ?? Math.min(candle.low, chart.analysis.vwap);
    return `${timeframe}: bearish pressure. Price may try ${formatMoney(current)} -> ${formatMoney(support)}; invalid if it reclaims ${formatMoney(candle.high)}.`;
  }
  return `${timeframe}: indecision. Wait for break above ${formatMoney(candle.high)} or below ${formatMoney(candle.low)} with volume.`;
}

function classifyWindowPattern(candle: PositionChartCandle, previous: PositionChartCandle | null, chart: PositionChartResponse, label: string, nextLabel: string) {
  const body = chartCandleBody(candle);
  const range = chartCandleRange(candle);
  const upperWick = candle.high - Math.max(candle.open, candle.close);
  const lowerWick = Math.min(candle.open, candle.close) - candle.low;
  const green = candle.close >= candle.open;
  const bodyPercent = body / range;
  const nearVwap = Math.abs(((candle.close - chart.analysis.vwap) / Math.max(1, chart.analysis.vwap)) * 100) <= 0.25;
  let name = green ? 'Bullish candle' : 'Bearish candle';
  let bias: 'Bullish' | 'Bearish' | 'Neutral' = green ? 'Bullish' : 'Bearish';
  let strength: 'Strong' | 'Moderate' | 'Low' = bodyPercent >= 0.65 ? 'Strong' : bodyPercent >= 0.35 ? 'Moderate' : 'Low';
  let expectation = green
    ? `${label}: buyers closed the block higher than open.`
    : `${label}: sellers closed the block lower than open.`;

  if (previous && green && previous.close < previous.open && candle.open <= previous.close && candle.close >= previous.open) {
    name = 'Bullish engulfing';
    bias = 'Bullish';
    strength = bodyPercent >= 0.55 ? 'Strong' : 'Moderate';
    expectation = `${label}: current block engulfed the previous red body; upside continuation is possible if the next candle holds above ${formatMoney(candle.open)}.`;
  } else if (previous && !green && previous.close >= previous.open && candle.open >= previous.close && candle.close <= previous.open) {
    name = 'Bearish engulfing';
    bias = 'Bearish';
    strength = bodyPercent >= 0.55 ? 'Strong' : 'Moderate';
    expectation = `${label}: current block engulfed the previous green body; downside continuation is possible if the next candle stays below ${formatMoney(candle.open)}.`;
  } else if (bodyPercent <= 0.18) {
    name = nearVwap ? 'VWAP doji / indecision' : 'Doji / indecision';
    bias = 'Neutral';
    strength = 'Low';
    expectation = `${label}: open and close are very close; direction is unclear until high/low breaks.`;
  } else if (lowerWick >= body * 2 && upperWick <= body * 0.9) {
    name = 'Hammer / lower-wick rejection';
    bias = 'Bullish';
    strength = lowerWick >= body * 3 ? 'Strong' : 'Moderate';
    expectation = `${label}: sellers pushed down but buyers rejected the low; bounce possible only if next candle holds above ${formatMoney(candle.low)}.`;
  } else if (upperWick >= body * 2 && lowerWick <= body * 0.9) {
    name = 'Shooting star / upper-wick rejection';
    bias = 'Bearish';
    strength = upperWick >= body * 3 ? 'Strong' : 'Moderate';
    expectation = `${label}: buyers pushed up but sellers rejected the high; weakness possible if next candle stays below ${formatMoney(candle.high)}.`;
  } else if (bodyPercent >= 0.75 && green) {
    name = 'Bullish marubozu / strong green block';
    bias = 'Bullish';
    strength = 'Strong';
    expectation = `${label}: strong buyer body; continuation possible while price holds above midpoint ${formatMoney((candle.open + candle.close) / 2)}.`;
  } else if (bodyPercent >= 0.75 && !green) {
    name = 'Bearish marubozu / strong red block';
    bias = 'Bearish';
    strength = 'Strong';
    expectation = `${label}: strong seller body; continuation possible while price stays below midpoint ${formatMoney((candle.open + candle.close) / 2)}.`;
  } else if (previous && candle.high <= previous.high && candle.low >= previous.low) {
    name = 'Inside bar compression';
    bias = 'Neutral';
    strength = 'Moderate';
    expectation = `${label}: compressed inside previous block; next move needs high/low breakout confirmation.`;
  } else if (previous && candle.high > previous.high && candle.low < previous.low) {
    name = 'Outside bar expansion';
    bias = green ? 'Bullish' : 'Bearish';
    strength = 'Moderate';
    expectation = `${label}: range expanded both sides; follow the close direction only if volume confirms.`;
  }

  return {
    label,
    nextLabel,
    name,
    bias,
    strength,
    expectation,
    nextMove: patternMoveText(bias, nextLabel, candle, chart),
    volume: candle.volume,
  };
}

function multiWindowCandleForecast(chart: PositionChartResponse) {
  const candles = chart.candles;
  const windows = [
    { size: 1, label: 'Last 1 min candle', nextLabel: 'Next 1 min' },
    { size: 5, label: 'Last 5 min block', nextLabel: 'Next 5 min' },
    { size: 10, label: 'Last 10 min block', nextLabel: 'Next 10 min' },
  ];
  return windows.map((window) => {
    const currentBlock = aggregateChartCandles(candles.slice(-window.size));
    const previousBlock = aggregateChartCandles(candles.slice(-window.size * 2, -window.size));
    if (!currentBlock) {
      return null;
    }
    return classifyWindowPattern(currentBlock, previousBlock, chart, window.label, window.nextLabel);
  }).filter((item): item is NonNullable<typeof item> => Boolean(item));
}

function UrgentExitModal({
  position,
  onView,
  onDismiss,
}: {
  position: OpenPositionItem;
  onView: () => void;
  onDismiss: () => void;
}) {
  const [chartData, setChartData] = useState<PositionChartResponse | null>(null);
  const [chartError, setChartError] = useState('');

  useEffect(() => {
    let cancelled = false;
    setChartData(null);
    setChartError('');
    api.positionChart(position.id)
      .then((response) => {
        if (!cancelled) {
          setChartData(response);
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setChartError(error instanceof Error ? error.message : 'Unable to load candle pattern.');
        }
      });
    return () => {
      cancelled = true;
    };
  }, [position.id, position.lastReviewedAt, position.reviewCount]);

  const forecasts = chartData ? multiWindowCandleForecast(chartData) : [];

  return (
    <div className="urgent-exit-backdrop" role="presentation">
      <div className="urgent-exit-modal" role="alertdialog" aria-modal="true" aria-labelledby="urgent-exit-title">
        <div className="urgent-exit-icon">
          <AlertTriangle size={28} />
        </div>
        <div>
          <p className="eyebrow">Algo risk warning</p>
          <h2 id="urgent-exit-title">{position.symbol} needs immediate attention</h2>
          {position.reviewWarnings.some((warning) => warning.toUpperCase().includes('URGENT EXIT')) ? (
            <p>{urgentExitMessage(position)}</p>
          ) : null}
          {forecasts.length && chartData ? (
            <div className="urgent-candle-forecast">
              <div>
                <span>Candle pattern forecast</span>
                <strong>Last 1m / 5m / 10m read</strong>
                <small>Each block is calculated separately from stored 1-minute candles.</small>
              </div>
              <div className="urgent-candle-steps">
                {forecasts.map((forecast) => (
                  <article key={forecast.label}>
                    <span>{forecast.label}</span>
                    <strong>{forecast.name}</strong>
                    <small>{forecast.bias} / {forecast.strength} / Vol {formatCompactVolume(forecast.volume)}</small>
                    <p>{forecast.expectation}</p>
                    <p>{forecast.nextMove}</p>
                  </article>
                ))}
              </div>
            </div>
          ) : (
            <div className="urgent-candle-forecast muted">
              <span>Candle pattern</span>
              <strong>{chartError || 'Loading candle pattern forecast'}</strong>
            </div>
          )}
          <div className="urgent-exit-levels">
            <Field label="Side" value={position.side} />
            <Field label="Current" value={formatMoney(position.currentPrice)} />
            <Field label="Stop-loss" value={formatMoney(position.stopLoss)} tone="negative" />
            <Field label="P/L" value={formatPercent(position.pnlPercent)} tone={(position.pnlPercent ?? 0) >= 0 ? 'positive' : 'negative'} />
          </div>
          <div className="urgent-exit-actions">
            <button className="primary-button danger-button" onClick={onView}>
              <Eye size={18} />
              View position
            </button>
            <button className="secondary-button" onClick={onDismiss}>
              <X size={18} />
              Dismiss
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}

function PositionCandlestickChart({ chart }: { chart: PositionChartResponse }) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const visibleRangeRef = useRef<LogicalRange | null>(null);
  const hasFitInitialContentRef = useRef(false);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) {
      return;
    }
    container.innerHTML = '';
    const chartApi = createChart(container, {
      autoSize: true,
      height: 390,
      layout: {
        background: { type: ColorType.Solid, color: '#ffffff' },
        textColor: '#2f3328',
      },
      localization: {
        locale: 'en-IN',
        timeFormatter: (time: Time) => formatChartIstTime(time, true),
      },
      grid: {
        vertLines: { color: '#eef0e7' },
        horzLines: { color: '#eef0e7' },
      },
      rightPriceScale: {
        borderColor: '#d8dccd',
      },
      leftPriceScale: {
        visible: true,
        borderColor: '#d8dccd',
        textColor: '#6d735f',
      },
      timeScale: {
        borderColor: '#d8dccd',
        timeVisible: true,
        secondsVisible: false,
        tickMarkFormatter: (time: Time) => formatChartIstTime(time),
      },
    });

    const candleSeries = chartApi.addSeries(CandlestickSeries, {
      upColor: '#0f8a5f',
      downColor: '#c33f32',
      borderVisible: false,
      wickUpColor: '#0f8a5f',
      wickDownColor: '#c33f32',
    });
    const volumeSeries = chartApi.addSeries(HistogramSeries, {
      color: '#9aa58b',
      priceFormat: {
        type: 'custom',
        formatter: (value: number) => formatCompactVolume(value),
      },
      priceScaleId: 'left',
    });
    chartApi.priceScale('left').applyOptions({
      scaleMargins: {
        top: 0.78,
        bottom: 0,
      },
    });
    const vwapSeries = chartApi.addSeries(LineSeries, {
      color: '#2563eb',
      lineWidth: 2,
      priceLineVisible: false,
      lastValueVisible: false,
    });

    const candleData = chart.candles.map((candle) => ({
      time: toChartTime(candle.time),
      open: candle.open,
      high: candle.high,
      low: candle.low,
      close: candle.close,
    }));
    candleSeries.setData(candleData);
    volumeSeries.setData(chart.candles.map((candle) => ({
      time: toChartTime(candle.time),
      value: candle.volume,
      color: candle.close >= candle.open ? 'rgba(15, 138, 95, 0.28)' : 'rgba(195, 63, 50, 0.28)',
    })));
    const latestCandle = chart.candles[chart.candles.length - 1];
    if (latestCandle) {
      const volumeLegend = document.createElement('div');
      volumeLegend.className = 'position-chart-volume-legend';
      volumeLegend.textContent = `Vol ${formatCompactVolume(latestCandle.volume)}`;
      container.appendChild(volumeLegend);
    }
    if (chart.candles.length) {
      const first = toChartTime(chart.candles[0].time);
      const last = toChartTime(chart.candles[chart.candles.length - 1].time);
      vwapSeries.setData([
        { time: first, value: chart.analysis.vwap },
        { time: last, value: chart.analysis.vwap },
      ]);
    }

    addPriceLine(candleSeries, chart.entryPrice, '#3b3f35', 'Entry', LineStyle.Solid);
    addPriceLine(candleSeries, chart.stopLoss, '#c33f32', 'SL', LineStyle.Dashed);
    addPriceLine(candleSeries, chart.target1, '#0f8a5f', 'T1', LineStyle.Dotted);
    addPriceLine(candleSeries, chart.target2, '#0f8a5f', 'T2', LineStyle.Dotted);
    chart.analysis.supportLevels.forEach((level) => addPriceLine(candleSeries, level.price, '#7c9a2d', `S ${level.touches}`, LineStyle.Dashed));
    chart.analysis.resistanceLevels.forEach((level) => addPriceLine(candleSeries, level.price, '#a45f22', `R ${level.touches}`, LineStyle.Dashed));

    if (visibleRangeRef.current) {
      chartApi.timeScale().setVisibleLogicalRange(visibleRangeRef.current);
    } else if (!hasFitInitialContentRef.current) {
      chartApi.timeScale().fitContent();
      hasFitInitialContentRef.current = true;
    }
    const handleVisibleRangeChange = (range: LogicalRange | null) => {
      if (range) {
        visibleRangeRef.current = range;
      }
    };
    chartApi.timeScale().subscribeVisibleLogicalRangeChange(handleVisibleRangeChange);
    return () => {
      visibleRangeRef.current = chartApi.timeScale().getVisibleLogicalRange();
      chartApi.timeScale().unsubscribeVisibleLogicalRangeChange(handleVisibleRangeChange);
      chartApi.remove();
    };
  }, [chart]);

  return <div className="position-candle-chart" ref={containerRef} />;
}

function addPriceLine(
  series: ReturnType<IChartApi['addSeries']>,
  price: number | null | undefined,
  color: string,
  title: string,
  lineStyle: LineStyle,
) {
  if (price == null || Number.isNaN(price) || price <= 0) {
    return;
  }
  series.createPriceLine({
    price,
    color,
    lineWidth: 1,
    lineStyle,
    axisLabelVisible: true,
    title,
  });
}

function toChartTime(value: string): UTCTimestamp {
  return Math.floor(new Date(value).getTime() / 1000) as UTCTimestamp;
}

function AddPositionModal({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: (position: OpenPositionItem) => void | Promise<void>;
}) {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<StockSearchItem[]>([]);
  const [selectedStock, setSelectedStock] = useState<StockSearchItem | null>(null);
  const [searching, setSearching] = useState(false);
  const [analyzing, setAnalyzing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [quoteWarning, setQuoteWarning] = useState('');
  const [liveQuotePrice, setLiveQuotePrice] = useState<number | null>(null);
  const [recommendation, setRecommendation] = useState<PositionEntryRecommendation | null>(null);

  async function searchStocks() {
    const normalized = query.trim();
    if (normalized.length < 2) {
      setMessage('Enter at least 2 characters to search.');
      return;
    }
    setSearching(true);
    setMessage('');
    setSelectedStock(null);
    setQuoteWarning('');
    setLiveQuotePrice(null);
    setRecommendation(null);
    try {
      const matches = await api.searchStocks(normalized, 15);
      setResults(matches);
      if (!matches.length) {
        setMessage('No Zerodha instrument matched this company or symbol.');
      }
    } catch (searchError) {
      setMessage(searchError instanceof Error ? searchError.message : 'Unable to search stocks.');
    } finally {
      setSearching(false);
    }
  }

  async function selectStock(stock: StockSearchItem) {
    setSelectedStock(stock);
    setMessage('');
    setQuoteWarning('');
    setLiveQuotePrice(null);
    setRecommendation(null);
    setAnalyzing(true);
    try {
      const [quote, candles] = await Promise.all([
        api.zerodhaQuote(stock.symbol, stock.exchange),
        api.stockCandles(stock.symbol, '5m', stock.exchange),
      ]);
      if (quote.lastPrice && quote.lastPrice > 0) {
        setLiveQuotePrice(quote.lastPrice);
      } else {
        setQuoteWarning(quote.message || 'Live quote was unavailable. I will use the latest candle close if available.');
      }
      setRecommendation(buildPositionRecommendation(quote, candles.candles));
    } catch (quoteError) {
      setQuoteWarning(quoteError instanceof Error ? quoteError.message : 'Unable to build BUY/SELL recommendation for this stock.');
    } finally {
      setAnalyzing(false);
    }
  }

  async function createPosition() {
    let stockToOpen = selectedStock;
    if (!stockToOpen && results.length) {
      stockToOpen = results[0];
      setSelectedStock(stockToOpen);
    }
    if (!stockToOpen) {
      const normalized = query.trim();
      if (normalized.length < 2) {
        setMessage('Enter a company name or symbol first.');
        return;
      }
      setSaving(true);
      setMessage('');
      try {
        const matches = await api.searchStocks(normalized, 1);
        if (!matches.length) {
          setMessage('No Zerodha instrument matched this company or symbol.');
          return;
        }
        stockToOpen = matches[0];
        setResults(matches);
        setSelectedStock(stockToOpen);
        await selectStock(stockToOpen);
      } catch (searchError) {
        setMessage(searchError instanceof Error ? searchError.message : 'Unable to search stocks.');
        return;
      } finally {
        setSaving(false);
      }
    }
    if (!stockToOpen) {
      setMessage('Select a stock from the search result first.');
      return;
    }
    let tradePlan = recommendation;
    if (!tradePlan) {
      setAnalyzing(true);
      setMessage('');
      try {
        const [quote, candles] = await Promise.all([
          api.zerodhaQuote(stockToOpen.symbol, stockToOpen.exchange),
          api.stockCandles(stockToOpen.symbol, '5m', stockToOpen.exchange),
        ]);
        if (quote.lastPrice && quote.lastPrice > 0) {
          setLiveQuotePrice(quote.lastPrice);
        }
        tradePlan = buildPositionRecommendation(quote, candles.candles);
        setRecommendation(tradePlan);
      } catch (analysisError) {
        setMessage(analysisError instanceof Error ? analysisError.message : 'Unable to build BUY/SELL recommendation.');
        return;
      } finally {
        setAnalyzing(false);
      }
    }
    if (tradePlan.side === 'WAIT') {
      setMessage('The full-day candle read says WAIT. I will not open a position until the setup becomes BUY or SELL.');
      return;
    }
    const driftPercent = priceDriftPercent(tradePlan.entryPrice, tradePlan.livePrice);
    if (driftPercent > MAX_MANUAL_ENTRY_DRIFT_PERCENT) {
      setMessage(`The planned entry is ${driftPercent.toFixed(2)}% from live price. Rerun analysis near the trigger before adding this position.`);
      return;
    }

    const payload: OpenPositionRequest = {
      scanId: null,
      symbol: stockToOpen.symbol,
      companyName: stockToOpen.companyName,
      sector: stockToOpen.sector,
      exchange: stockToOpen.exchange,
      side: tradePlan.side,
      entryPrice: tradePlan.entryPrice,
      target1: tradePlan.target1,
      target2: tradePlan.target2,
      stopLoss: tradePlan.stopLoss,
      quantity: 1,
      originAction: tradePlan.side,
      originRank: 0,
      originConfidence: tradePlan.confidence,
    };

    setSaving(true);
    setMessage('');
    try {
      const created = await api.openPosition(payload);
      await onCreated(created);
    } catch (createError) {
      setMessage(createError instanceof Error ? createError.message : 'Unable to add position.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal add-position-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Manual Tracking</p>
            <h2>Add position</h2>
            <p>Search a stock. I will decide BUY or SELL, entry, targets, and stop-loss from live chart data.</p>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <section className="modal-section manual-position-section">
          <div className="stock-search-row">
            <input
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  searchStocks();
                }
              }}
              placeholder="Company name or symbol"
            />
            <button className="secondary-button" onClick={searchStocks} disabled={searching}>
              <Search size={17} />
              {searching ? 'Searching' : 'Search'}
            </button>
          </div>

          {results.length ? (
            <div className="stock-search-results">
              {results.map((stock) => {
                const active = selectedStock?.symbol === stock.symbol && selectedStock.exchange === stock.exchange;
                return (
                  <button
                    key={`${stock.exchange}-${stock.symbol}`}
                    className={active ? 'stock-search-result active' : 'stock-search-result'}
                    onClick={() => selectStock(stock)}
                  >
                    <strong>{stock.symbol}</strong>
                    <span>{stock.companyName}</span>
                    <small>{stock.exchange} / {stock.sector}</small>
                  </button>
                );
              })}
            </div>
          ) : null}
        </section>

        <section className="modal-section position-entry-panel">
          {selectedStock ? (
            <p className="position-entry-message">
              Selected {selectedStock.exchange}:{selectedStock.symbol}. {analyzing ? 'Analyzing chart, volume, and smart-money depth...' : liveQuotePrice ? `Live price Rs ${liveQuotePrice.toFixed(2)} loaded.` : 'Using latest available candle data.'}
            </p>
          ) : null}
          {recommendation ? <PositionEntryRecommendationCard recommendation={recommendation} /> : null}
          {quoteWarning ? <p className="position-entry-message warning-message">{quoteWarning}</p> : null}
          {message ? <p className="position-entry-message">{message}</p> : null}
        </section>

        <div className="modal-footer">
          <button className="secondary-button" onClick={onClose}>Cancel</button>
          <button className="primary-button" onClick={createPosition} disabled={saving || analyzing || recommendation?.side === 'WAIT'}>
            {saving ? 'Adding' : analyzing ? 'Analyzing' : 'Add position'}
          </button>
        </div>
      </div>
    </div>
  );
}

function PositionEntryRecommendationCard({ recommendation }: { recommendation: PositionEntryRecommendation }) {
  const actionable = recommendation.side === 'BUY' || recommendation.side === 'SELL';
  return (
    <div className="position-entry-recommendation">
      <div className="position-entry-recommendation-header">
        <div>
          <span>{actionable ? 'Suggested trade' : 'Suggested action'}</span>
          <strong>{recommendation.side}</strong>
          <small>{recommendation.confidence}% confidence / {recommendation.smartMoney}</small>
        </div>
        <StatusPill label={recommendation.side} tone={recommendation.side === 'BUY' ? 'buy' : recommendation.side === 'SELL' ? 'sell' : 'watch'} />
      </div>
      <p>{recommendation.summary}</p>
      <div className="entry-candle-pattern">
        <div>
          <span>Candle Pattern Intelligence</span>
          <strong>{recommendation.candlePattern.name}</strong>
          <small>{recommendation.candlePattern.bias} / {recommendation.candlePattern.strength} / {recommendation.candlePattern.context}</small>
        </div>
        <p>{recommendation.candlePattern.expectation}</p>
      </div>
      <div className="position-entry-levels">
        <Field label="Entry type" value={recommendation.entryType} tone="neutral" />
        <Field label="Entry zone" value={`${formatMoney(recommendation.entryZoneLow)} - ${formatMoney(recommendation.entryZoneHigh)}`} tone="neutral" />
        <Field label="Live price" value={formatMoney(recommendation.livePrice)} tone="neutral" />
        <Field label="Planned entry" value={formatMoney(recommendation.entryPrice)} tone="neutral" />
        <Field label="Trigger price" value={formatMoney(recommendation.triggerPrice)} tone="positive" />
        <Field label="Pullback price" value={formatMoney(recommendation.pullbackPrice)} tone="neutral" />
        <Field label="Target 1" value={formatMoney(recommendation.target1)} tone="positive" />
        <Field label="Target 2" value={formatMoney(recommendation.target2)} tone="positive" />
        <Field label="Target 3" value={formatMoney(recommendation.target3)} tone="positive" />
        <Field label="Stop-loss" value={formatMoney(recommendation.stopLoss)} tone="negative" />
      </div>
      <ul className="position-entry-reasons">
        {recommendation.reasons.slice(0, 6).map((reason) => <li key={reason}>{reason}</li>)}
      </ul>
      {recommendation.candlePatterns.length > 1 ? (
        <div className="entry-candle-pattern-list">
          {recommendation.candlePatterns.slice(1).map((pattern) => (
            <span key={`${pattern.name}-${pattern.bias}`}>{pattern.name}: {pattern.bias}</span>
          ))}
        </div>
      ) : null}
    </div>
  );
}

function PositionDetailModal({
  position,
  onClose,
  onClosePosition,
  closing,
}: {
  position: OpenPositionItem;
  onClose: () => void;
  onClosePosition: () => void;
  closing: boolean;
}) {
  const health = position.intradayHealth;
  const [dailyVolume, setDailyVolume] = useState<PositionDailyVolumeProfile | null>(position.dailyVolumeProfile);
  const [dailyVolumeLoading, setDailyVolumeLoading] = useState(!position.dailyVolumeProfile);
  const [dailyVolumeError, setDailyVolumeError] = useState('');
  const [chartData, setChartData] = useState<PositionChartResponse | null>(null);
  const [chartLoading, setChartLoading] = useState(true);
  const [chartError, setChartError] = useState('');
  const rawLogItems = rawReviewLogItems(position.reviewEvidence);
  const warningItems = uniqueItems(position.reviewWarnings);
  const dayRangePosition = health ? Math.max(0, Math.min(100, health.dayRangePositionPercent)) : 0;
  const vwapTone = health && health.distanceFromVwapPercent >= 0 ? 'positive' : 'negative';
  const trendText = health?.trendStrengthLabel?.toLowerCase() ?? '';
  const trendTone = trendText.includes('choppy') ? 'neutral' : trendText.includes('bullish') ? 'positive' : 'negative';
  const bookText = `${health?.orderBookSignal ?? ''} ${health?.orderBookConfidence ?? ''}`.toLowerCase();
  const bookTone = bookText.includes('low') || bookText.includes('seller') || bookText.includes('missing') ? 'negative' : bookText.includes('buyer') ? 'positive' : 'neutral';
  const target3 = target3ForPosition(position);

  useEffect(() => {
    let cancelled = false;
    setDailyVolume(position.dailyVolumeProfile);
    setDailyVolumeError('');
    if (position.dailyVolumeProfile) {
      setDailyVolumeLoading(false);
      return () => {
        cancelled = true;
      };
    }
    setDailyVolumeLoading(true);
    api.positionDailyVolumeProfile(position.id)
      .then((profile) => {
        if (!cancelled) {
          setDailyVolume(profile);
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setDailyVolumeError(error instanceof Error ? error.message : 'Unable to load daily volume profile.');
        }
      })
      .finally(() => {
        if (!cancelled) {
          setDailyVolumeLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [position.id, position.dailyVolumeProfile]);

  useEffect(() => {
    let cancelled = false;
    let timer: number | undefined;

    async function loadChart(scheduleNext = false) {
      setChartError('');
      try {
        const response = await api.positionChart(position.id);
        if (!cancelled) {
          setChartData(response);
        }
      } catch (error) {
        if (!cancelled) {
          setChartError(error instanceof Error ? error.message : 'Unable to load position chart.');
        }
      } finally {
        if (!cancelled) {
          setChartLoading(false);
          if (scheduleNext && position.status === 'OPEN') {
            timer = window.setTimeout(() => loadChart(true), POSITIONS_AUTO_REFRESH_MS);
          }
        }
      }
    }

    setChartLoading(true);
    loadChart(true);
    return () => {
      cancelled = true;
      if (timer) {
        window.clearTimeout(timer);
      }
    };
  }, [position.id, position.status]);

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal position-modal intraday-position-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Position #{position.id}</p>
            <h2>{position.symbol} / {position.companyName}</h2>
            <p>{position.exchange} / {position.sector} / Opened {formatDateTime(position.openedAt)}</p>
            <div className="position-header-status">
              <div>
                <span>Next action</span>
                <strong>{labelText(position.suggestionAction)}</strong>
                <small>{position.suggestionStrength}</small>
              </div>
              <div>
                <span>Freshness</span>
                <strong>{health?.quoteFreshness ?? position.sourceStatus}</strong>
                <small>{formatDateTime(health?.lastTradeTime ?? position.lastReviewedAt)}</small>
              </div>
            </div>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="position-chip-row">
          <StatusPill label={position.side} tone={position.side === 'BUY' ? 'buy' : 'sell'} />
          <StatusPill label={labelText(position.suggestionAction)} tone={suggestionTone(position.suggestionAction)} />
          <StatusPill label={position.status} tone={position.status === 'OPEN' ? 'buy' : 'neutral'} />
          <span>Review #{position.reviewCount}</span>
          <span>Next {formatDateTime(position.nextReviewAt)}</span>
        </div>

        <section className="position-advice-panel">
          <h3>Latest Advice</h3>
          <p>{position.suggestionSummary}</p>
        </section>

        <section className="position-chart-panel">
          <div className="panel-heading">
            <div>
              <h3>1-Min Candle Chart</h3>
              <span>{chartData ? `${chartData.candles.length} candles / ${chartData.sourceStatus}` : 'Loading candles'}</span>
            </div>
            <span>{chartData ? formatDateTime(chartData.fetchedAt) : '-'}</span>
          </div>
          {chartError ? (
            <p className="position-entry-message warning-message">{chartError}</p>
          ) : chartLoading ? (
            <div className="chart-loading">Loading chart</div>
          ) : chartData && chartData.candles.length ? (
            <>
              <PositionCandlestickChart chart={chartData} />
              <div className="position-chart-summary">
                <article>
                  <span>Trend</span>
                  <strong>{chartData.analysis.trend}</strong>
                  <small>{chartData.analysis.suggestedAction} / {chartData.analysis.confidence}%</small>
                </article>
                <article>
                  <span>Support</span>
                  <strong>{chartData.analysis.supportLevels[0] ? formatMoney(chartData.analysis.supportLevels[0].price) : '-'}</strong>
                  <small>{chartData.analysis.supportLevels.map((level) => formatMoney(level.price)).join(' / ') || 'No nearby support'}</small>
                </article>
                <article>
                  <span>Resistance</span>
                  <strong>{chartData.analysis.resistanceLevels[0] ? formatMoney(chartData.analysis.resistanceLevels[0].price) : '-'}</strong>
                  <small>{chartData.analysis.resistanceLevels.map((level) => formatMoney(level.price)).join(' / ') || 'No nearby resistance'}</small>
                </article>
                <article>
                  <span>VWAP / RSI</span>
                  <strong>{formatMoney(chartData.analysis.vwap)}</strong>
                  <small>RSI {chartData.analysis.rsi.toFixed(2)} / EMA {formatMoney(chartData.analysis.ema9)}-{formatMoney(chartData.analysis.ema20)}</small>
                </article>
                <article>
                  <span>Candle pattern</span>
                  <strong>{chartData.analysis.primaryPattern?.name ?? 'No clear pattern'}</strong>
                  <small>{chartData.analysis.primaryPattern?.bias ?? 'Neutral'} / {chartData.analysis.primaryPattern?.strength ?? 'Low'}</small>
                </article>
              </div>
              <p className="position-chart-prediction">{chartData.analysis.prediction}</p>
              {chartData.analysis.primaryPattern ? (
                <div className="candle-pattern-intelligence">
                  <div>
                    <span>Pattern expectation</span>
                    <strong>{chartData.analysis.primaryPattern.expectation}</strong>
                    <small>{chartData.analysis.primaryPattern.context}</small>
                  </div>
                  {chartData.analysis.candlePatterns.length > 1 ? (
                    <ul>
                      {chartData.analysis.candlePatterns.slice(1).map((pattern) => (
                        <li key={`${pattern.name}-${pattern.bias}`}>
                          <strong>{pattern.name}</strong>
                          <span>{pattern.bias} / {pattern.strength}</span>
                        </li>
                      ))}
                    </ul>
                  ) : null}
                </div>
              ) : null}
              <ul className="position-chart-reasons">
                {chartData.analysis.reasons.map((reason) => <li key={reason}>{reason}</li>)}
              </ul>
            </>
          ) : (
            <div className="chart-loading">No completed 1-minute candles are stored yet.</div>
          )}
        </section>

        {health ? (
          <section className="position-intraday-dashboard">
            <article className="position-panel span-2">
              <div className="panel-heading">
                <h3>Price, VWAP & Range</h3>
                <span className={vwapTone}>{formatPercent(health.distanceFromVwapPercent)} from VWAP</span>
              </div>
              <div className="range-meter" aria-label="Day range position">
                <div style={{ width: `${dayRangePosition}%` }} />
              </div>
              <div className="position-field-grid compact">
                <Field label="Current" value={formatMoney(health.currentPrice)} />
                <Field label="Open" value={formatMoney(health.open)} />
                <Field label="Entry price" value={formatMoney(position.entryPrice)} />
                <Field label="P/L" value={formatPercent(position.pnlPercent)} tone={(position.pnlPercent ?? 0) >= 0 ? 'positive' : 'negative'} />
                <Field label="High" value={formatMoney(health.high)} />
                <Field label="Low" value={formatMoney(health.low)} />
                <Field label="Previous close" value={formatMoney(health.previousClose)} help="Yesterday's closing price used as the reference for today's move." />
                <Field label="Quote prev close" value={formatMoney(health.quotePreviousClose)} help="Previous close as received from Zerodha quote OHLC close. It should usually match previous close." />
                <Field label="Net change" value={formatSignedMoney(health.netChange)} tone={(health.netChange ?? 0) >= 0 ? 'positive' : 'negative'} help="Current price minus previous close. Negative means the stock is below yesterday's close." />
                <Field label="Day change" value={formatPercent(health.dayChangePercent)} tone={health.dayChangePercent >= 0 ? 'positive' : 'negative'} help="Net change shown as a percentage of previous close." />
                <Field label="Open gap" value={formatPercent(health.openGapPercent)} tone={health.openGapPercent >= 0 ? 'positive' : 'negative'} />
                <Field label="Day range position" value={`${health.dayRangePositionPercent.toFixed(2)}%`} help="Where current price sits between today's low and high. 0% is day low, 100% is day high." />
              </div>
              <div className="position-compare-row">
                <Field label="VWAP" value={formatMoney(health.computedVwap)} help="Our candle-based volume weighted average price: sum(price * volume) divided by sum(volume)." />
                <Field label="Exchange avg price" value={formatMoney(health.exchangeAveragePrice)} help="Zerodha quote average_price, an exchange/session average trade price used as a cross-check." />
                <Field label="Distance from VWAP" value={formatPercent(health.distanceFromVwapPercent)} tone={vwapTone} help="Current price compared with our VWAP. Below VWAP can show intraday weakness." />
                <Field label="VWAP sanity gap" value={formatPercent(health.vwapSanityGapPercent)} tone={Math.abs(health.vwapSanityGapPercent ?? 0) > 0.75 ? 'negative' : 'neutral'} help="Difference between our computed VWAP and Zerodha exchange average price. Large gap means data/calculation should be checked." />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>Trend Strength</h3>
                <span className={trendTone}>{health.trendStrengthLabel}</span>
              </div>
              <div className="position-field-grid">
                <Field label="EMA trend" value={health.emaTrendState} />
                <Field label="EMA9" value={formatMoney(health.ema9)} />
                <Field label="EMA20" value={formatMoney(health.ema20)} />
                <Field label="RSI" value={health.rsi.toFixed(2)} />
                <Field label="Price trend" value={health.priceTrendState} />
                <Field label="ATR" value={`${formatMoney(health.atr)} / ${formatPercent(health.atrPercent)}`} />
                <Field label="ATR stop distance" value={formatMoney(health.atrStopDistance)} />
                <Field label="ADX" value={health.adx == null ? '-' : health.adx.toFixed(2)} />
                <Field label="+DI / -DI" value={`${health.plusDi == null ? '-' : health.plusDi.toFixed(2)} / ${health.minusDi == null ? '-' : health.minusDi.toFixed(2)}`} />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>Volume</h3>
                <span>{health.volumeShockLabel}</span>
              </div>
              <div className="position-field-grid">
                <Field label="Volume" value={formatNumber(health.volume)} />
                <Field label="Average volume" value={formatNumber(health.averageVolume)} />
                <Field label="Relative volume" value={formatRatio(health.relativeVolume)} />
                <Field label="Volume shock" value={`${health.volumeShockLabel} / ${formatRatioPercent(health.relativeVolume)} of avg`} />
                <Field label="Last quantity" value={formatNumber(health.lastQuantity)} />
                <Field label="Today volume" value={formatNumber(dailyVolume?.todayVolume)} help="Zerodha cumulative traded volume captured once when this position was opened." />
                <Field label="5D avg daily volume" value={formatNumber(dailyVolume?.averageVolume5Day)} help={`Uses ${dailyVolume?.daysUsed5Day ?? 0} completed daily candles before today.`} />
                <Field label="5D daily RVOL" value={formatRatio(dailyVolume?.relativeVolume5Day)} help="Today volume divided by 5 completed trading-day average volume." />
                <Field label="15D avg daily volume" value={formatNumber(dailyVolume?.averageVolume15Day)} help={`Uses ${dailyVolume?.daysUsed15Day ?? 0} completed daily candles before today.`} />
                <Field label="15D daily RVOL" value={formatRatio(dailyVolume?.relativeVolume15Day)} />
                <Field label="30D avg daily volume" value={formatNumber(dailyVolume?.averageVolume30Day)} help={`Uses ${dailyVolume?.daysUsed30Day ?? 0} completed daily candles before today.`} />
                <Field label="30D daily RVOL" value={formatRatio(dailyVolume?.relativeVolume30Day)} />
                <Field label="6M avg daily volume" value={formatNumber(dailyVolume?.averageVolume6Month)} help={`Uses ${dailyVolume?.daysUsed6Month ?? 0} completed daily candles before today.`} />
                <Field label="6M daily RVOL" value={formatRatio(dailyVolume?.relativeVolume6Month)} />
                <Field label="1Y avg daily volume" value={formatNumber(dailyVolume?.averageVolume1Year)} help={`Uses ${dailyVolume?.daysUsed1Year ?? 0} completed daily candles before today.`} />
                <Field label="1Y daily RVOL" value={formatRatio(dailyVolume?.relativeVolume1Year)} />
                <Field label="5 DMA" value={dmaLabel(dailyVolume?.dma5, dailyVolume?.distanceFromDma5Percent)} help="Average close of last 5 completed daily candles and current price distance from it." />
                <Field label="10 DMA" value={dmaLabel(dailyVolume?.dma10, dailyVolume?.distanceFromDma10Percent)} />
                <Field label="20 DMA" value={dmaLabel(dailyVolume?.dma20, dailyVolume?.distanceFromDma20Percent)} />
                <Field label="50 DMA" value={dmaLabel(dailyVolume?.dma50, dailyVolume?.distanceFromDma50Percent)} />
                <Field label="100 DMA" value={dmaLabel(dailyVolume?.dma100, dailyVolume?.distanceFromDma100Percent)} />
                <Field label="200 DMA" value={dmaLabel(dailyVolume?.dma200, dailyVolume?.distanceFromDma200Percent)} />
                <Field label="Volume profile captured" value={dailyVolumeLoading ? 'Loading' : formatDateTime(dailyVolume?.capturedAt)} help={dailyVolumeError || dailyVolume?.warning || dailyVolume?.sourceStatus || 'Captured once and then reused from the saved position.'} />
              </div>
            </article>

            <article className="position-panel span-2">
              <div className="panel-heading">
                <h3>Minute History</h3>
                <span>{health.minuteMomentumState}</span>
              </div>
              <p className="panel-note">{health.minuteHistorySummary}</p>
              <div className="position-field-grid compact">
                <Field label="Snapshots" value={String(health.minuteSnapshotCount)} />
                <Field label="Latest minute" value={formatDateTime(health.latestMinuteSnapshotAt)} />
                <Field label="1 min change" value={formatPercent(health.oneMinuteChangePercent)} tone={(health.oneMinuteChangePercent ?? 0) >= 0 ? 'positive' : 'negative'} />
                <Field label="5 min change" value={formatPercent(health.fiveMinuteChangePercent)} tone={(health.fiveMinuteChangePercent ?? 0) >= 0 ? 'positive' : 'negative'} />
                <Field label="Tracked high" value={formatMoney(health.positionHighSinceOpen)} />
                <Field label="Drawdown from high" value={formatPercent(health.drawdownFromPositionHighPercent)} tone={(health.drawdownFromPositionHighPercent ?? 0) < -0.5 ? 'negative' : 'neutral'} />
                <Field label="Rising / falling" value={`${health.risingMinuteCount} / ${health.fallingMinuteCount}`} />
                <Field label="Volume trend" value={health.minuteVolumeTrend} />
                <Field label="History signal" value={health.minuteHistorySignal} />
              </div>
            </article>

            <article className="position-panel span-2">
              <div className="panel-heading">
                <h3>Order Book & Depth</h3>
                <span className={bookTone}>{health.orderBookSignal} / {health.orderBookConfidence}</span>
              </div>
              <div className="order-book-table">
                <div>
                  <span>Best bid</span>
                  <strong>{formatMoney(health.bestBid)}</strong>
                  <small>{formatNumber(health.bestBidQuantity)} qty / {formatNumber(health.bestBidOrders)} orders</small>
                </div>
                <div>
                  <span>Best ask</span>
                  <strong>{formatMoney(health.bestAsk)}</strong>
                  <small>{formatNumber(health.bestAskQuantity)} qty / {formatNumber(health.bestAskOrders)} orders</small>
                </div>
                <div>
                  <span>Buy side</span>
                  <strong>{formatNumber(health.buyQuantity)}</strong>
                  <small>{formatNumber(health.buyDepthQuantity)} visible depth</small>
                </div>
                <div>
                  <span>Sell side</span>
                  <strong>{formatNumber(health.sellQuantity)}</strong>
                  <small>{formatNumber(health.sellDepthQuantity)} visible depth</small>
                </div>
              </div>
              <div className="position-compare-row">
                <Field label="Spread" value={formatPercent(health.spreadPercent)} />
                <Field label="Order book" value={health.orderBookSignal} tone={bookTone} />
                <Field label="Depth imbalance" value={health.orderBookImbalancePercent == null ? '-' : `${health.orderBookImbalancePercent.toFixed(0)}%`} tone={bookTone} />
                <Field label="Confidence" value={health.orderBookConfidence} tone={bookTone} />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>Risk & Levels</h3>
                <span>{position.suggestionStrength}</span>
              </div>
              <div className="position-field-grid">
                <Field label="Target 1" value={formatMoney(position.target1)} />
                <Field label="Target 2" value={formatMoney(position.target2)} />
                <Field label="Target 3" value={formatMoney(target3)} />
                <Field label="Stop-loss" value={formatMoney(position.stopLoss)} />
                <Field label="Lower circuit" value={formatMoney(health.lowerCircuitLimit)} />
                <Field label="Upper circuit" value={formatMoney(health.upperCircuitLimit)} />
                <Field label="To upper circuit" value={formatPercent(health.distanceFromUpperCircuitPercent)} />
                <Field label="From lower circuit" value={formatPercent(health.distanceFromLowerCircuitPercent)} />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>F&O / Freshness</h3>
                <span>{health.quoteFreshness}</span>
              </div>
              <div className="position-field-grid">
                <Field label="OI" value={formatOpenInterest(health.openInterest)} help="Open interest applies to futures/options contracts. For equity symbols this is usually not applicable." />
                <Field label="OI day high" value={formatOpenInterest(health.openInterestDayHigh)} help="Highest open interest seen today for an F&O instrument." />
                <Field label="OI day low" value={formatOpenInterest(health.openInterestDayLow)} help="Lowest open interest seen today for an F&O instrument." />
                <Field label="OI reading" value={oiReading(health.openInterest, health.openInterestDayHigh, health.openInterestDayLow)} help="Shows whether current OI is near today's high, low, or middle. Equity symbols show not applicable." />
                <Field label="OI change" value={health.openInterestChange == null ? '-' : formatSignedNumber(health.openInterestChange)} help="Current OI minus previous saved review OI. Requires at least two reviews of an F&O instrument." />
                <Field label="OI change %" value={formatPercent(health.openInterestChangePercent)} help="OI change compared with previous saved review OI." />
                <Field label="F&O buildup" value={health.futuresBuildUp || 'Not available'} help="Price up + OI up = Long buildup. Price down + OI up = Short buildup. Price up + OI down = Short covering. Price down + OI down = Long unwinding." />
                <Field label="Quote time" value={formatDateTime(health.quoteTimestamp)} />
                <Field label="Last trade" value={formatDateTime(health.lastTradeTime)} />
              </div>
            </article>
          </section>
        ) : null}

        <details className="expandable-section modal-expandable-section">
          <summary>
            <span>Bullish probability formula</span>
            <small>{position.bullishProbability?.totalScore ?? '-'}/100</small>
          </summary>
          <BullishFormulaPanel position={position} />
        </details>

        {rawLogItems.length ? (
          <details className="expandable-section modal-expandable-section">
            <summary>
              <span>Raw Review Log</span>
              <small>{rawLogItems.length} items</small>
            </summary>
            <ul>
              {rawLogItems.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
            </ul>
          </details>
        ) : null}

        {warningItems.length ? (
          <details className="expandable-section modal-expandable-section" open>
            <summary>
              <span>Warnings</span>
              <small>{warningItems.length} items</small>
            </summary>
            <ul>
              {warningItems.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
            </ul>
          </details>
        ) : null}

        {position.lastError ? (
          <section className="modal-section">
            <h3>Last error</h3>
            <p>{position.lastError}</p>
          </section>
        ) : null}

        <div className="modal-footer sticky-footer">
          {position.status === 'OPEN' ? (
            <button className="primary-button" onClick={onClosePosition} disabled={closing}>
              {closing ? 'Closing' : 'Close position'}
            </button>
          ) : null}
          <button className="secondary-button" onClick={onClose}>Done</button>
        </div>
      </div>
    </div>
  );

  /*
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal position-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Position #{position.id}</p>
            <h2>{position.symbol} · {position.companyName}</h2>
            <p>{position.sector} · Opened {formatDateTime(position.openedAt)}</p>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="modal-status-row">
          <StatusPill label={position.side} tone={position.side === 'BUY' ? 'buy' : 'sell'} />
          <StatusPill label={labelText(position.suggestionAction)} tone={suggestionTone(position.suggestionAction)} />
          <strong>{formatPercent(position.pnlPercent)}</strong>
          <span>{position.suggestionStrength}</span>
          <StatusPill label={position.status} tone={position.status === 'OPEN' ? 'buy' : 'neutral'} />
        </div>

        <div className="detail-grid">
          <DetailMetric label="Entry" value={formatMoney(position.entryPrice)} />
          <DetailMetric label="Current" value={formatMoney(position.currentPrice)} />
          <DetailMetric label="Target 1" value={formatMoney(position.target1)} />
          <DetailMetric label="Target 2" value={formatMoney(position.target2)} />
          <DetailMetric label="Stop-loss" value={formatMoney(position.stopLoss)} />
          <DetailMetric label="Review count" value={String(position.reviewCount)} />
        </div>

        {position.intradayHealth ? (
          <section className="position-health-grid">
            <article>
              <h3>Price Reference</h3>
              <DetailMetric label="Current" value={formatMoney(position.intradayHealth.currentPrice)} />
              <DetailMetric label="Previous close" value={formatMoney(position.intradayHealth.previousClose)} />
              <DetailMetric label="Quote prev close" value={formatMoney(position.intradayHealth.quotePreviousClose)} />
              <DetailMetric label="Net change" value={formatSignedMoney(position.intradayHealth.netChange)} />
              <DetailMetric label="Day change" value={formatPercent(position.intradayHealth.dayChangePercent)} />
              <DetailMetric label="Open / High / Low" value={`${formatMoney(position.intradayHealth.open)} / ${formatMoney(position.intradayHealth.high)} / ${formatMoney(position.intradayHealth.low)}`} />
            </article>
            <article>
              <h3>VWAP Sanity</h3>
              <DetailMetric label="Computed VWAP" value={formatMoney(position.intradayHealth.computedVwap)} />
              <DetailMetric label="Exchange avg price" value={formatMoney(position.intradayHealth.exchangeAveragePrice)} />
              <DetailMetric label="VWAP sanity gap" value={formatPercent(position.intradayHealth.vwapSanityGapPercent)} />
              <DetailMetric label="VWAP distance" value={formatPercent(position.intradayHealth.distanceFromVwapPercent)} />
              <DetailMetric label="Open gap" value={formatPercent(position.intradayHealth.openGapPercent)} />
              <DetailMetric label="Range position" value={`${position.intradayHealth.dayRangePositionPercent.toFixed(0)}%`} />
            </article>
            <article>
              <h3>Trend Strength</h3>
              <DetailMetric label="EMA state" value={position.intradayHealth.emaTrendState} />
              <DetailMetric label="Price state" value={position.intradayHealth.priceTrendState} />
              <DetailMetric label="ATR" value={`${formatMoney(position.intradayHealth.atr)} (${formatPercent(position.intradayHealth.atrPercent)})`} />
              <DetailMetric label="ATR stop distance" value={formatMoney(position.intradayHealth.atrStopDistance)} />
              <DetailMetric label="ADX" value={position.intradayHealth.adx == null ? '-' : position.intradayHealth.adx.toFixed(2)} />
              <DetailMetric label="+DI / -DI" value={`${position.intradayHealth.plusDi == null ? '-' : position.intradayHealth.plusDi.toFixed(2)} / ${position.intradayHealth.minusDi == null ? '-' : position.intradayHealth.minusDi.toFixed(2)}`} />
              <DetailMetric label="Strength" value={position.intradayHealth.trendStrengthLabel} />
            </article>
            <article>
              <h3>Volume & Liquidity</h3>
              <DetailMetric label="Volume" value={formatNumber(position.intradayHealth.volume)} />
              <DetailMetric label="Average volume" value={formatNumber(position.intradayHealth.averageVolume)} />
              <DetailMetric label="Relative volume" value={formatRatio(position.intradayHealth.relativeVolume)} />
              <DetailMetric label="Last quantity" value={formatNumber(position.intradayHealth.lastQuantity)} />
              <DetailMetric label="Volume shock" value={position.intradayHealth.volumeShockLabel} />
              <DetailMetric label="Today volume" value={formatNumber(dailyVolume?.todayVolume)} />
              <DetailMetric label="5D avg daily / RVOL" value={`${formatNumber(dailyVolume?.averageVolume5Day)} / ${formatRatio(dailyVolume?.relativeVolume5Day)}`} />
              <DetailMetric label="15D avg daily / RVOL" value={`${formatNumber(dailyVolume?.averageVolume15Day)} / ${formatRatio(dailyVolume?.relativeVolume15Day)}`} />
              <DetailMetric label="30D avg daily / RVOL" value={`${formatNumber(dailyVolume?.averageVolume30Day)} / ${formatRatio(dailyVolume?.relativeVolume30Day)}`} />
              <DetailMetric label="6M avg daily / RVOL" value={`${formatNumber(dailyVolume?.averageVolume6Month)} / ${formatRatio(dailyVolume?.relativeVolume6Month)}`} />
              <DetailMetric label="1Y avg daily / RVOL" value={`${formatNumber(dailyVolume?.averageVolume1Year)} / ${formatRatio(dailyVolume?.relativeVolume1Year)}`} />
              <DetailMetric label="5 / 10 DMA" value={`${dmaLabel(dailyVolume?.dma5, dailyVolume?.distanceFromDma5Percent)} / ${dmaLabel(dailyVolume?.dma10, dailyVolume?.distanceFromDma10Percent)}`} />
              <DetailMetric label="20 / 50 DMA" value={`${dmaLabel(dailyVolume?.dma20, dailyVolume?.distanceFromDma20Percent)} / ${dmaLabel(dailyVolume?.dma50, dailyVolume?.distanceFromDma50Percent)}`} />
              <DetailMetric label="100 / 200 DMA" value={`${dmaLabel(dailyVolume?.dma100, dailyVolume?.distanceFromDma100Percent)} / ${dmaLabel(dailyVolume?.dma200, dailyVolume?.distanceFromDma200Percent)}`} />
            </article>
            <article>
              <h3>Order Book</h3>
              <DetailMetric label="Best bid" value={`${formatMoney(position.intradayHealth.bestBid)} / ${formatNumber(position.intradayHealth.bestBidQuantity)} / ${formatNumber(position.intradayHealth.bestBidOrders)} orders`} />
              <DetailMetric label="Best ask" value={`${formatMoney(position.intradayHealth.bestAsk)} / ${formatNumber(position.intradayHealth.bestAskQuantity)} / ${formatNumber(position.intradayHealth.bestAskOrders)} orders`} />
              <DetailMetric label="Spread" value={formatPercent(position.intradayHealth.spreadPercent)} />
              <DetailMetric label="Imbalance" value={`${position.intradayHealth.orderBookSignal}${position.intradayHealth.orderBookImbalancePercent == null ? '' : ` (${position.intradayHealth.orderBookImbalancePercent.toFixed(0)}%)`}`} />
              <DetailMetric label="Confidence" value={position.intradayHealth.orderBookConfidence} />
            </article>
            <article>
              <h3>Depth & Flow</h3>
              <DetailMetric label="Buy quantity" value={formatNumber(position.intradayHealth.buyQuantity)} />
              <DetailMetric label="Sell quantity" value={formatNumber(position.intradayHealth.sellQuantity)} />
              <DetailMetric label="Buy depth" value={formatNumber(position.intradayHealth.buyDepthQuantity)} />
              <DetailMetric label="Sell depth" value={formatNumber(position.intradayHealth.sellDepthQuantity)} />
            </article>
            <article>
              <h3>Limits / OI</h3>
              <DetailMetric label="Lower circuit" value={formatMoney(position.intradayHealth.lowerCircuitLimit)} />
              <DetailMetric label="Upper circuit" value={formatMoney(position.intradayHealth.upperCircuitLimit)} />
              <DetailMetric label="From lower circuit" value={formatPercent(position.intradayHealth.distanceFromLowerCircuitPercent)} />
              <DetailMetric label="To upper circuit" value={formatPercent(position.intradayHealth.distanceFromUpperCircuitPercent)} />
              <DetailMetric label="OI" value={formatNumber(position.intradayHealth.openInterest)} />
              <DetailMetric label="OI day high" value={formatNumber(position.intradayHealth.openInterestDayHigh)} />
              <DetailMetric label="OI day low" value={formatNumber(position.intradayHealth.openInterestDayLow)} />
            </article>
            <article>
              <h3>Freshness</h3>
              <DetailMetric label="Quote freshness" value={position.intradayHealth.quoteFreshness} />
              <DetailMetric label="Quote timestamp" value={formatDateTime(position.intradayHealth.quoteTimestamp)} />
              <DetailMetric label="Last trade" value={formatDateTime(position.intradayHealth.lastTradeTime)} />
            </article>
          </section>
        ) : null}

        <details className="expandable-section modal-expandable-section">
          <summary>
            <span>Bullish probability formula</span>
            <small>{position.bullishProbability?.totalScore ?? '—'}/100</small>
          </summary>
          <BullishFormulaPanel position={position} />
        </details>

        <section className="modal-section">
          <h3>Latest advice</h3>
          <p>{position.suggestionSummary}</p>
        </section>

        <section className="modal-section">
          <h3>Evidence</h3>
          <ul>
            {position.reviewEvidence.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
          </ul>
        </section>

        <section className="modal-section">
          <h3>Warnings</h3>
          <ul>
            {position.reviewWarnings.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
          </ul>
        </section>

        {position.lastError ? (
          <section className="modal-section">
            <h3>Last error</h3>
            <p>{position.lastError}</p>
          </section>
        ) : null}

        <div className="modal-footer">
          {position.status === 'OPEN' ? (
            <button className="primary-button" onClick={onClosePosition} disabled={closing}>
              {closing ? 'Closing' : 'Close position'}
            </button>
          ) : null}
          <button className="secondary-button" onClick={onClose}>Done</button>
        </div>
      </div>
    </div>
  );
  */
}

function DetailMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="detail-metric">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

function Field({
  label,
  value,
  tone = 'neutral',
  help,
}: {
  label: string;
  value: string;
  tone?: 'positive' | 'negative' | 'neutral';
  help?: string;
}) {
  return (
    <div className={`position-field ${tone}`}>
      <span className="position-field-label">
        {label}
        {help ? (
          <button className="field-help" type="button" title={help} aria-label={`${label} help`}>
            <HelpCircle size={13} />
          </button>
        ) : null}
      </span>
      <strong>{value}</strong>
    </div>
  );
}
