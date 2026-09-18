package com.aiceo.ism.market;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.aiceo.ism.stocks.StockCandle;
import com.aiceo.ism.stocks.StockCandlesResponse;

@Service
public class ZerodhaHistoricalCandleService {
    private static final String PROVIDER = "zerodha";
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter REQUEST_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter KITE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ");

    private final ZerodhaAuthConfig config;
    private final BrokerSessionRepository brokerSessionRepository;
    private final ZerodhaQuoteService zerodhaQuoteService;
    private final ZerodhaInstrumentRepository instrumentRepository;
    private final ZerodhaApiThrottle apiThrottle;
    private final RestTemplate restTemplate = new RestTemplate();

    public ZerodhaHistoricalCandleService(
            ZerodhaAuthConfig config,
            BrokerSessionRepository brokerSessionRepository,
            ZerodhaQuoteService zerodhaQuoteService,
            ZerodhaInstrumentRepository instrumentRepository,
            ZerodhaApiThrottle apiThrottle
    ) {
        this.config = config;
        this.brokerSessionRepository = brokerSessionRepository;
        this.zerodhaQuoteService = zerodhaQuoteService;
        this.instrumentRepository = instrumentRepository;
        this.apiThrottle = apiThrottle;
    }

    public StockCandlesResponse candles(String symbol, String exchange, String interval) {
        String normalizedSymbol = normalizeSymbol(symbol);
        String normalizedInterval = normalizeUiInterval(interval);
        String normalizedExchange = normalizeExchange(exchange);

        if (!config.configured()) {
            return unavailable(normalizedSymbol, normalizedInterval);
        }

        return brokerSessionRepository.find(PROVIDER)
                .map(session -> fetch(session, normalizedSymbol, normalizedExchange, normalizedInterval, null))
                .orElseGet(() -> unavailable(normalizedSymbol, normalizedInterval));
    }

    public StockCandlesResponse candles(String symbol, String exchange, String interval, ZerodhaQuoteResponse quote) {
        String normalizedSymbol = normalizeSymbol(symbol);
        String normalizedInterval = normalizeUiInterval(interval);
        String normalizedExchange = normalizeExchange(exchange);

        if (!config.configured()) {
            return unavailable(normalizedSymbol, normalizedInterval);
        }

        return brokerSessionRepository.find(PROVIDER)
                .map(session -> fetch(session, normalizedSymbol, normalizedExchange, normalizedInterval, quote))
                .orElseGet(() -> unavailable(normalizedSymbol, normalizedInterval));
    }

    public StockCandlesResponse dailyPriceCandles(String symbol, String exchange, int lookbackDays) {
        String normalizedSymbol = normalizeSymbol(symbol);
        String normalizedExchange = normalizeExchange(exchange);
        int days = Math.max(5, Math.min(420, lookbackDays));
        if (!config.configured()) {
            return unavailable(normalizedSymbol, "day");
        }
        return brokerSessionRepository.find(PROVIDER)
                .map(session -> fetchDailyPriceCandles(session, normalizedSymbol, normalizedExchange, days))
                .orElseGet(() -> unavailable(normalizedSymbol, "day"));
    }

    public StockCandlesResponse todayMinuteCandles(String symbol, String exchange, OffsetDateTime to) {
        OffsetDateTime normalizedTo = to == null ? OffsetDateTime.now(INDIA_ZONE) : to.withOffsetSameInstant(INDIA_ZONE.getRules().getOffset(to.toInstant()));
        OffsetDateTime from = normalizedTo.toLocalDate().atTime(9, 15).atZone(INDIA_ZONE).toOffsetDateTime();
        return minuteCandles(symbol, exchange, from, normalizedTo);
    }

    public StockCandlesResponse minuteCandles(String symbol, String exchange, OffsetDateTime from, OffsetDateTime to) {
        String normalizedSymbol = normalizeSymbol(symbol);
        String normalizedExchange = normalizeExchange(exchange);
        OffsetDateTime normalizedTo = to == null ? OffsetDateTime.now(INDIA_ZONE) : to.withOffsetSameInstant(INDIA_ZONE.getRules().getOffset(to.toInstant()));
        OffsetDateTime normalizedFrom = from == null
                ? normalizedTo.toLocalDate().atTime(9, 15).atZone(INDIA_ZONE).toOffsetDateTime()
                : from.withOffsetSameInstant(INDIA_ZONE.getRules().getOffset(from.toInstant()));
        if (!config.configured() || normalizedFrom.isAfter(normalizedTo)) {
            return unavailable(normalizedSymbol, "1m");
        }
        return brokerSessionRepository.find(PROVIDER)
                .map(session -> fetchRange(session, normalizedSymbol, normalizedExchange, "1m", normalizedFrom, normalizedTo, null))
                .orElseGet(() -> unavailable(normalizedSymbol, "1m"));
    }

    public List<OiCandle> dailyOiCandles(long instrumentToken, OffsetDateTime to) {
        return dailyOiCandleResult(instrumentToken, to).candles();
    }

    public OiCandleResult dailyOiCandleResult(long instrumentToken, OffsetDateTime to) {
        return dailyOiCandleResult(instrumentToken, to, false);
    }

    public OiCandleResult dailyOiCandleResult(long instrumentToken, OffsetDateTime to, boolean forceContinuous) {
        if (!config.configured() || instrumentToken <= 0) {
            return new OiCandleResult(List.of(), "Zerodha config is missing or instrument token is invalid.");
        }
        OffsetDateTime normalizedTo = to == null ? OffsetDateTime.now(INDIA_ZONE) : to;
        OffsetDateTime from = normalizedTo.minusDays(45);
        return brokerSessionRepository.find(PROVIDER)
                .map(session -> {
                    if (forceContinuous) {
                        return fetchOiCandles(session, instrumentToken, from, normalizedTo, true);
                    }
                    OiCandleResult direct = fetchOiCandles(session, instrumentToken, from, normalizedTo, false);
                    if (!direct.candles().isEmpty()) {
                        return direct;
                    }
                    OiCandleResult continuous = fetchOiCandles(session, instrumentToken, from, normalizedTo, true);
                    if (!continuous.candles().isEmpty()) {
                        String warning = direct.hasWarning()
                                ? "Direct historical OI lookup was empty. Used continuous futures daily OI fallback. Direct detail: " + direct.warning()
                                : "Direct historical OI lookup was empty. Used continuous futures daily OI fallback.";
                        return new OiCandleResult(continuous.candles(), warning);
                    }
                    String warning = direct.hasWarning() ? direct.warning() : "Direct historical OI lookup returned no candles.";
                    if (continuous.hasWarning()) {
                        warning = warning + " Continuous fallback detail: " + continuous.warning();
                    }
                    return new OiCandleResult(List.of(), warning);
                })
                .orElseGet(() -> new OiCandleResult(List.of(), "Zerodha access token is not stored. Complete Zerodha Login first."));
    }

    private StockCandlesResponse fetch(
            BrokerSession session,
            String symbol,
            String exchange,
            String interval,
            ZerodhaQuoteResponse providedQuote
    ) {
        ZerodhaInstrument instrument = instrumentRepository.find(exchange, symbol).orElse(null);
        ZerodhaQuoteResponse quote = usableQuote(providedQuote, symbol, exchange)
                ? providedQuote
                : zerodhaQuoteService.quote(symbol, exchange);
        Long instrumentToken = instrument == null ? null : instrument.instrumentToken();
        if (instrumentToken == null) {
            instrumentToken = quote.instrumentToken();
        }
        if (instrumentToken == null) {
            return unavailable(symbol, interval);
        }

        OffsetDateTime to = quote == null ? OffsetDateTime.now(INDIA_ZONE) : quote.timestamp();
        OffsetDateTime windowStart = to.minusHours(interval.equals("15m") ? 9 : interval.equals("1m") ? 2 : 4);
        OffsetDateTime marketOpenSameDay = to.toLocalDate().atTime(9, 15).atZone(INDIA_ZONE).toOffsetDateTime();
        OffsetDateTime from = marketOpenSameDay.isBefore(to) && marketOpenSameDay.isAfter(windowStart)
                ? marketOpenSameDay
                : windowStart;
        return fetchRange(session, symbol, exchange, interval, from, to, instrumentToken);
    }

    private StockCandlesResponse fetchRange(
            BrokerSession session,
            String symbol,
            String exchange,
            String interval,
            OffsetDateTime from,
            OffsetDateTime to,
            Long knownInstrumentToken
    ) {
        Long instrumentToken = knownInstrumentToken;
        if (instrumentToken == null) {
            ZerodhaInstrument instrument = instrumentRepository.find(exchange, symbol).orElse(null);
            if (instrument != null) {
                instrumentToken = instrument.instrumentToken();
            }
        }
        if (instrumentToken == null) {
            ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(symbol, exchange);
            instrumentToken = quote.instrumentToken();
        }
        if (instrumentToken == null) {
            return unavailable(symbol, interval);
        }

        URI uri = UriComponentsBuilder
                .fromHttpUrl(config.apiBaseUrl() + "/instruments/historical/" + instrumentToken + "/" + kiteInterval(interval))
                .queryParam("from", from.format(REQUEST_TIME))
                .queryParam("to", to.format(REQUEST_TIME))
                .build()
                .encode()
                .toUri();

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Kite-Version", "3");
        headers.set("Authorization", "token " + config.apiKey() + ":" + session.accessToken());

        try {
            ResponseEntity<Map> response = apiThrottle.execute(() -> restTemplate.exchange(
                            uri,
                            HttpMethod.GET,
                            new HttpEntity<>(headers),
                            Map.class
                    )
            );
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return unavailable(symbol, interval);
            }

            Object dataObject = response.getBody().get("data");
            if (!(dataObject instanceof Map<?, ?> data)) {
                return unavailable(symbol, interval);
            }

            Object candleObject = data.get("candles");
            if (!(candleObject instanceof List<?> rawCandles)) {
                return unavailable(symbol, interval);
            }

            List<StockCandle> candles = new ArrayList<>();
            for (Object rawCandle : rawCandles) {
                if (rawCandle instanceof List<?> row && row.size() >= 6) {
                    candles.add(new StockCandle(
                            parseTimestamp(row.get(0)),
                            decimal(row.get(1)),
                            decimal(row.get(2)),
                            decimal(row.get(3)),
                            decimal(row.get(4)),
                            wholeNumber(row.get(5))
                    ));
                }
            }

            if (candles.isEmpty()) {
                return unavailable(symbol, interval);
            }

            return new StockCandlesResponse(
                    symbol,
                    interval,
                    "live",
                    OffsetDateTime.now(INDIA_ZONE),
                    candles
            );
        } catch (RuntimeException exception) {
            return unavailable(symbol, interval);
        }
    }

    private OiCandleResult fetchOiCandles(BrokerSession session, long instrumentToken, OffsetDateTime from, OffsetDateTime to, boolean continuous) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(config.apiBaseUrl() + "/instruments/historical/" + instrumentToken + "/day")
                .queryParam("from", from.format(REQUEST_TIME))
                .queryParam("to", to.format(REQUEST_TIME))
                .queryParam("oi", "1");
        if (continuous) {
            builder.queryParam("continuous", "1");
        }
        URI uri = builder
                .build()
                .encode()
                .toUri();

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Kite-Version", "3");
        headers.set("Authorization", "token " + config.apiKey() + ":" + session.accessToken());

        try {
            ResponseEntity<Map> response = apiThrottle.execute(() -> restTemplate.exchange(
                            uri,
                            HttpMethod.GET,
                            new HttpEntity<>(headers),
                            Map.class
                    )
            );
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return new OiCandleResult(List.of(), historicalOiLabel(continuous) + " returned HTTP " + response.getStatusCode().value() + ".");
            }
            Object dataObject = response.getBody().get("data");
            if (!(dataObject instanceof Map<?, ?> data)) {
                return new OiCandleResult(List.of(), historicalOiLabel(continuous) + " response did not include data.");
            }
            Object candleObject = data.get("candles");
            if (!(candleObject instanceof List<?> rawCandles)) {
                return new OiCandleResult(List.of(), historicalOiLabel(continuous) + " response did not include candles.");
            }
            List<OiCandle> candles = new ArrayList<>();
            for (Object rawCandle : rawCandles) {
                if (rawCandle instanceof List<?> row && row.size() >= 7) {
                    OffsetDateTime timestamp = parseTimestamp(row.get(0));
                    candles.add(new OiCandle(
                            timestamp.toLocalDate(),
                            decimal(row.get(4)),
                            wholeNumber(row.get(6))
                    ));
                }
            }
            if (candles.isEmpty()) {
                return new OiCandleResult(List.of(), historicalOiLabel(continuous) + " returned no daily candles with OI in the requested range.");
            }
            return new OiCandleResult(candles, "");
        } catch (RuntimeException exception) {
            return new OiCandleResult(List.of(), historicalOiLabel(continuous) + " failed: " + exception.getMessage());
        }
    }

    private StockCandlesResponse fetchDailyPriceCandles(BrokerSession session, String symbol, String exchange, int lookbackDays) {
        ZerodhaInstrument instrument = instrumentRepository.find(exchange, symbol).orElse(null);
        ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(symbol, exchange);
        Long instrumentToken = instrument == null ? null : instrument.instrumentToken();
        if (instrumentToken == null && quote != null) {
            instrumentToken = quote.instrumentToken();
        }
        if (instrumentToken == null) {
            return unavailable(symbol, "day");
        }
        OffsetDateTime to = quote == null || quote.timestamp() == null ? OffsetDateTime.now(INDIA_ZONE) : quote.timestamp();
        OffsetDateTime from = to.minusDays(lookbackDays);
        URI uri = UriComponentsBuilder
                .fromHttpUrl(config.apiBaseUrl() + "/instruments/historical/" + instrumentToken + "/day")
                .queryParam("from", from.format(REQUEST_TIME))
                .queryParam("to", to.format(REQUEST_TIME))
                .build()
                .encode()
                .toUri();

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Kite-Version", "3");
        headers.set("Authorization", "token " + config.apiKey() + ":" + session.accessToken());

        try {
            ResponseEntity<Map> response = apiThrottle.execute(() -> restTemplate.exchange(
                            uri,
                            HttpMethod.GET,
                            new HttpEntity<>(headers),
                            Map.class
                    )
            );
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return unavailable(symbol, "day");
            }
            Object dataObject = response.getBody().get("data");
            if (!(dataObject instanceof Map<?, ?> data)) {
                return unavailable(symbol, "day");
            }
            Object candleObject = data.get("candles");
            if (!(candleObject instanceof List<?> rawCandles)) {
                return unavailable(symbol, "day");
            }
            List<StockCandle> candles = new ArrayList<>();
            for (Object rawCandle : rawCandles) {
                if (rawCandle instanceof List<?> row && row.size() >= 6) {
                    candles.add(new StockCandle(
                            parseTimestamp(row.get(0)),
                            decimal(row.get(1)),
                            decimal(row.get(2)),
                            decimal(row.get(3)),
                            decimal(row.get(4)),
                            wholeNumber(row.get(5))
                    ));
                }
            }
            if (candles.isEmpty()) {
                return unavailable(symbol, "day");
            }
            return new StockCandlesResponse(symbol, "day", "live", OffsetDateTime.now(INDIA_ZONE), candles);
        } catch (RuntimeException exception) {
            return unavailable(symbol, "day");
        }
    }

    private String historicalOiLabel(boolean continuous) {
        return continuous ? "Zerodha continuous historical OI API" : "Zerodha historical OI API";
    }

    private boolean usableQuote(ZerodhaQuoteResponse quote, String symbol, String exchange) {
        return quote != null
                && "success".equalsIgnoreCase(quote.status())
                && quote.timestamp() != null
                && quote.instrumentKey() != null
                && quote.instrumentKey().equalsIgnoreCase(exchange + ":" + symbol);
    }

    private StockCandlesResponse unavailable(String symbol, String interval) {
        return new StockCandlesResponse(symbol, interval, "unavailable", OffsetDateTime.now(INDIA_ZONE), List.of());
    }

    private String normalizeSymbol(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return "RELIANCE";
        }
        return symbol.trim().toUpperCase();
    }

    private String normalizeExchange(String exchange) {
        if (exchange == null || exchange.isBlank()) {
            return "NSE";
        }
        return exchange.trim().toUpperCase();
    }

    private String normalizeUiInterval(String interval) {
        if (interval == null || interval.isBlank()) {
            return "5m";
        }
        return switch (interval.toLowerCase()) {
            case "1m", "minute" -> "1m";
            case "15m", "15minute" -> "15m";
            default -> "5m";
        };
    }

    private String kiteInterval(String interval) {
        return switch (interval) {
            case "1m" -> "minute";
            case "15m" -> "15minute";
            default -> "5minute";
        };
    }

    private OffsetDateTime parseTimestamp(Object value) {
        if (value == null) {
            return OffsetDateTime.now(INDIA_ZONE);
        }
        String text = String.valueOf(value);
        try {
            return OffsetDateTime.parse(text);
        } catch (Exception ignored) {
            try {
                return OffsetDateTime.parse(text, KITE_TIME);
            } catch (Exception ignoredAgain) {
                try {
                    return LocalDateTime.parse(text, REQUEST_TIME).atZone(INDIA_ZONE).toOffsetDateTime();
                } catch (Exception ignoredRequestTime) {
                    try {
                        return LocalDate.parse(text).atStartOfDay(INDIA_ZONE).toOffsetDateTime();
                    } catch (Exception ignoredDate) {
                        return OffsetDateTime.now(INDIA_ZONE);
                    }
                }
            }
        }
    }

    private double decimal(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return 0;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private long wholeNumber(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    public record OiCandle(LocalDate date, double close, long openInterest) {
    }

    public record OiCandleResult(List<OiCandle> candles, String warning) {
        public boolean hasWarning() {
            return warning != null && !warning.isBlank();
        }
    }
}
