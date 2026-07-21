package com.aiceo.ism.market;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StockCandlesResponse;

@Component
public class ZerodhaMarketDataProvider implements MarketDataProvider {
    private static final String EXCHANGE = "NSE";

    private final ZerodhaQuoteService quoteService;
    private final ZerodhaHistoricalCandleService candleService;
    private final IntradayIndicatorCalculator indicatorCalculator;
    private final ZerodhaInstrumentRepository instrumentRepository;
    private final AppSettingsService appSettingsService;
    private final int defaultStockUniverseLimit;
    private final int defaultBreadthSymbolLimit;
    private final AtomicReference<Map<String, ZerodhaQuoteResponse>> preparedQuotes =
            new AtomicReference<>(Map.of());
    private final ThreadLocal<String> lastSourceStatus = ThreadLocal.withInitial(() -> "live");

    public ZerodhaMarketDataProvider(
            ZerodhaQuoteService quoteService,
            ZerodhaHistoricalCandleService candleService,
            IntradayIndicatorCalculator indicatorCalculator,
            ZerodhaInstrumentRepository instrumentRepository,
            AppSettingsService appSettingsService,
            @Value("${app.zerodha-stock-universe-limit:100}") int stockUniverseLimit,
            @Value("${app.market-context.breadth-symbol-limit:50}") int breadthSymbolLimit
    ) {
        this.quoteService = quoteService;
        this.candleService = candleService;
        this.indicatorCalculator = indicatorCalculator;
        this.instrumentRepository = instrumentRepository;
        this.appSettingsService = appSettingsService;
        this.defaultStockUniverseLimit = Math.max(1, stockUniverseLimit);
        this.defaultBreadthSymbolLimit = Math.max(10, breadthSymbolLimit);
    }

    @Override
    public List<Stock> listStocks() {
        return listStocks(stockUniverseLimit());
    }

    @Override
    public List<Stock> listStocks(int limit) {
        int normalizedLimit = Math.max(1, Math.min(limit, stockUniverseLimit()));
        return instrumentRepository.listEquityStocks(EXCHANGE, normalizedLimit);
    }

    @Override
    public void prepareIntradayScan(List<Stock> stocks) {
        if (stocks == null || stocks.isEmpty()) {
            preparedQuotes.set(Map.of());
            return;
        }
        List<String> symbols = stocks.stream()
                .map(Stock::symbol)
                .filter(symbol -> symbol != null && !symbol.isBlank())
                .map(String::toUpperCase)
                .distinct()
                .toList();
        Map<String, ZerodhaQuoteResponse> quotes = new ConcurrentHashMap<>();
        stocks.stream()
                .filter(stock -> stock.symbol() != null && !stock.symbol().isBlank())
                .collect(java.util.stream.Collectors.groupingBy(this::exchangeFor))
                .forEach((exchange, exchangeStocks) -> {
                    List<String> exchangeSymbols = exchangeStocks.stream()
                            .map(Stock::symbol)
                            .map(String::toUpperCase)
                            .distinct()
                            .toList();
                    quoteService.quotes(exchangeSymbols, exchange)
                            .forEach((symbol, quote) -> quotes.put(cacheKey(exchange, symbol), quote));
                });
        preparedQuotes.set(new ConcurrentHashMap<>(quotes));
    }

    @Override
    public void finishIntradayScan() {
        preparedQuotes.set(Map.of());
    }

    @Override
    public MarketContext marketContext() {
        ZerodhaQuoteResponse nifty = quoteService.quote("NIFTY 50", EXCHANGE);
        ZerodhaQuoteResponse bankNifty = quoteService.quote("NIFTY BANK", EXCHANGE);
        if (!isLive(nifty) || !isLive(bankNifty)) {
            throw new IllegalStateException("Zerodha index quotes are unavailable. NIFTY 50 status: "
                    + statusMessage(nifty) + "; NIFTY BANK status: " + statusMessage(bankNifty)
                    + ". Complete Zerodha login again and confirm the Kite app has quote access.");
        }

        double niftyChange = changePercent(nifty);
        double bankNiftyChange = changePercent(bankNifty);
        String marketBias = niftyChange >= 0.25 && bankNiftyChange >= 0 ? "Bullish"
                : niftyChange <= -0.25 && bankNiftyChange <= 0 ? "Bearish"
                : "Neutral";
        String preferredSide = marketBias.equals("Bearish") ? "Sell" : "Buy";
        String riskEnvironment = Math.abs(niftyChange) >= 1.0 || Math.abs(bankNiftyChange) >= 1.0 ? "High" : "Medium";
        BreadthSnapshot breadth = breadthSnapshot();

        return new MarketContext(
                marketBias,
                riskEnvironment,
                preferredSide,
                round(niftyChange),
                round(bankNiftyChange),
                0,
                breadth.summary(),
                breadth.advances(),
                breadth.declines(),
                breadth.unchanged(),
                breadth.leadingSectors(),
                breadth.laggingSectors(),
                sourceStatus(),
                newestTimestamp(nifty.timestamp(), bankNifty.timestamp())
        );
    }

    private BreadthSnapshot breadthSnapshot() {
        List<Stock> stocks = listStocks(Math.min(breadthSymbolLimit(), stockUniverseLimit()));
        List<String> symbols = stocks.stream().map(Stock::symbol).distinct().toList();
        Map<String, ZerodhaQuoteResponse> quotes = quoteService.quotes(symbols, EXCHANGE);
        int advances = 0;
        int declines = 0;
        int unchanged = 0;
        Map<String, List<Double>> sectorChanges = new LinkedHashMap<>();

        for (Stock stock : stocks) {
            ZerodhaQuoteResponse quote = quotes.get(stock.symbol());
            if (!isLive(quote)) {
                continue;
            }
            double change = changePercent(quote);
            if (change > 0.05) {
                advances++;
            } else if (change < -0.05) {
                declines++;
            } else {
                unchanged++;
            }
            sectorChanges.computeIfAbsent(stock.sector(), ignored -> new java.util.ArrayList<>()).add(change);
        }

        List<SectorMove> sectors = sectorChanges.entrySet().stream()
                .map(entry -> new SectorMove(entry.getKey(), entry.getValue().stream().mapToDouble(Double::doubleValue).average().orElse(0)))
                .toList();
        List<String> leaders = sectors.stream()
                .sorted(Comparator.comparingDouble(SectorMove::changePercent).reversed())
                .limit(3)
                .map(sector -> sector.name() + " " + signed(sector.changePercent()))
                .toList();
        List<String> laggards = sectors.stream()
                .sorted(Comparator.comparingDouble(SectorMove::changePercent))
                .limit(3)
                .map(sector -> sector.name() + " " + signed(sector.changePercent()))
                .toList();
        int checked = advances + declines + unchanged;
        String summary = checked == 0
                ? "Live index quotes from Zerodha; breadth unavailable from liquid universe quotes."
                : "Liquid universe breadth: " + advances + " advances, " + declines + " declines, " + unchanged + " unchanged from " + checked + " checked stocks.";
        return new BreadthSnapshot(summary, advances, declines, unchanged, leaders, laggards);
    }

    private String signed(double value) {
        return (value >= 0 ? "+" : "") + round(value) + "%";
    }

    @Override
    public IntradaySnapshot intradaySnapshot(String symbol) {
        return intradaySnapshot(new Stock(symbol, symbol, "Unknown", EXCHANGE));
    }

    @Override
    public IntradaySnapshot intradaySnapshot(Stock stock) {
        String symbol = normalizeSymbol(stock == null ? null : stock.symbol());
        String exchange = exchangeFor(stock);
        ZerodhaQuoteResponse quote = preparedQuote(symbol, exchange);
        if (!isLive(quote)) {
            quote = quoteService.quote(symbol, exchange);
        }
        if (!isLive(quote)) {
            throw new IllegalStateException("Zerodha quote is unavailable for " + exchange + ":" + symbol + ".");
        }

        double currentPrice = valueOr(quote.lastPrice(), 0);
        double open = valueOr(quote.open(), currentPrice);
        double high = valueOr(quote.high(), Math.max(currentPrice, open));
        double low = valueOr(quote.low(), Math.min(currentPrice, open));
        double previousClose = valueOr(quote.close(), open);
        StockCandlesResponse candles = candleService.candles(symbol, exchange, "5m", quote);
        if (!"live".equalsIgnoreCase(candles.sourceStatus()) || candles.candles().isEmpty()) {
            lastSourceStatus.set("live-quote");
            return quoteOnlySnapshot(quote, symbol, currentPrice, open, high, low, previousClose);
        }
        lastSourceStatus.set("live");
        IntradayIndicatorSnapshot indicators = indicatorCalculator.calculate(candles.candles(), currentPrice);

        return new IntradaySnapshot(
                quote.symbol(),
                currentPrice,
                open,
                high,
                low,
                previousClose,
                indicators.currentCandleVolume(),
                indicators.averageCandleVolume(),
                indicators.relativeVolume(),
                indicators.vwap(),
                indicators.ema9(),
                indicators.ema20(),
                indicators.rsi(),
                indicators.atr(),
                indicators.openingRangeHigh(),
                indicators.openingRangeLow()
        );
    }

    @Override
    public IntradaySnapshot fastIntradaySnapshot(Stock stock) {
        String symbol = normalizeSymbol(stock == null ? null : stock.symbol());
        String exchange = exchangeFor(stock);
        ZerodhaQuoteResponse quote = preparedQuote(symbol, exchange);
        if (!isLive(quote)) {
            quote = quoteService.quote(symbol, exchange);
        }
        if (!isLive(quote)) {
            throw new IllegalStateException("Zerodha quote is unavailable for " + exchange + ":" + symbol + ".");
        }
        double currentPrice = valueOr(quote.lastPrice(), 0);
        double open = valueOr(quote.open(), currentPrice);
        double high = valueOr(quote.high(), Math.max(currentPrice, open));
        double low = valueOr(quote.low(), Math.min(currentPrice, open));
        double previousClose = valueOr(quote.close(), open);
        lastSourceStatus.set("live-quote");
        return quoteOnlySnapshot(quote, symbol, currentPrice, open, high, low, previousClose);
    }

    @Override
    public String sourceStatus() {
        return lastSourceStatus.get();
    }

    private IntradaySnapshot quoteOnlySnapshot(
            ZerodhaQuoteResponse quote,
            String symbol,
            double currentPrice,
            double open,
            double high,
            double low,
            double previousClose
    ) {
        long volume = quote.volume() == null ? 0 : Math.max(0, quote.volume());
        long averageVolume = Math.max(1, volume);
        double vwap = round((high + low + currentPrice) / 3.0);
        double ema9 = round((currentPrice * 0.65) + (open * 0.35));
        double ema20 = round((currentPrice * 0.45) + (previousClose * 0.55));
        double rsi = currentPrice > previousClose ? 55 : currentPrice < previousClose ? 45 : 50;
        double atr = Math.max(high - low, currentPrice * 0.006);
        return new IntradaySnapshot(
                symbol,
                currentPrice,
                open,
                high,
                low,
                previousClose,
                volume,
                averageVolume,
                1.0,
                vwap,
                ema9,
                ema20,
                rsi,
                atr,
                0,
                0
        );
    }

    private boolean isLive(ZerodhaQuoteResponse quote) {
        return quote != null
                && "success".equalsIgnoreCase(quote.status())
                && quote.lastPrice() != null
                && quote.lastPrice() > 0;
    }

    private int stockUniverseLimit() {
        return Math.max(1, appSettingsService.intValue("zerodha.stock-universe-limit", defaultStockUniverseLimit));
    }

    private int breadthSymbolLimit() {
        return Math.max(10, appSettingsService.intValue("market.breadth-symbol-limit", defaultBreadthSymbolLimit));
    }

    private String statusMessage(ZerodhaQuoteResponse quote) {
        if (quote == null) {
            return "no response";
        }
        return quote.status() + " (" + quote.message() + ")";
    }

    private ZerodhaQuoteResponse preparedQuote(String symbol, String exchange) {
        if (symbol == null || symbol.isBlank()) {
            return null;
        }
        return preparedQuotes.get().get(cacheKey(exchange, symbol));
    }

    private String cacheKey(String exchange, String symbol) {
        return normalizeExchange(exchange) + ":" + normalizeSymbol(symbol);
    }

    private String exchangeFor(Stock stock) {
        if (stock == null || stock.exchange() == null || stock.exchange().isBlank()) {
            return EXCHANGE;
        }
        return normalizeExchange(stock.exchange());
    }

    private String normalizeSymbol(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return "RELIANCE";
        }
        return symbol.trim().toUpperCase();
    }

    private String normalizeExchange(String exchange) {
        if (exchange == null || exchange.isBlank()) {
            return EXCHANGE;
        }
        return exchange.trim().toUpperCase();
    }

    private double changePercent(ZerodhaQuoteResponse quote) {
        double close = valueOr(quote.close(), 0);
        if (close <= 0) {
            return 0;
        }
        return (quote.lastPrice() - close) / close * 100;
    }

    private double valueOr(Double value, double fallback) {
        return value == null ? fallback : value;
    }

    private OffsetDateTime newestTimestamp(OffsetDateTime first, OffsetDateTime second) {
        if (first == null) {
            return second == null ? OffsetDateTime.now() : second;
        }
        if (second == null) {
            return first;
        }
        return first.isAfter(second) ? first : second;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record SectorMove(String name, double changePercent) {
    }

    private record BreadthSnapshot(
            String summary,
            int advances,
            int declines,
            int unchanged,
            List<String> leadingSectors,
            List<String> laggingSectors
    ) {
    }
}
