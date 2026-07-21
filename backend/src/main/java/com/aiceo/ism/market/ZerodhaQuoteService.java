package com.aiceo.ism.market;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class ZerodhaQuoteService {
    private static final String PROVIDER = "zerodha";

    private final ZerodhaAuthConfig config;
    private final BrokerSessionRepository brokerSessionRepository;
    private final ZerodhaApiThrottle apiThrottle;
    private final RestTemplate restTemplate = new RestTemplate();

    public ZerodhaQuoteService(
            ZerodhaAuthConfig config,
            BrokerSessionRepository brokerSessionRepository,
            ZerodhaApiThrottle apiThrottle
    ) {
        this.config = config;
        this.brokerSessionRepository = brokerSessionRepository;
        this.apiThrottle = apiThrottle;
    }

    public ZerodhaQuoteResponse quote(String symbol, String exchange) {
        String normalizedSymbol = normalizeSymbol(symbol);
        String normalizedExchange = normalizeExchange(exchange);
        String instrumentKey = normalizedExchange + ":" + normalizedSymbol;

        if (!config.configured()) {
            return unavailable(normalizedExchange, normalizedSymbol, instrumentKey, "Zerodha config is missing.");
        }

        return brokerSessionRepository.find(PROVIDER)
                .map(session -> fetchQuote(session, normalizedExchange, normalizedSymbol, instrumentKey))
                .orElseGet(() -> unavailable(
                        normalizedExchange,
                        normalizedSymbol,
                        instrumentKey,
                        "Zerodha access token is not stored yet. Complete Zerodha Login first."
                ));
    }

    public Map<String, ZerodhaQuoteResponse> quotes(List<String> symbols, String exchange) {
        String normalizedExchange = normalizeExchange(exchange);
        List<String> normalizedSymbols = symbols == null ? List.of() : symbols.stream()
                .filter(symbol -> symbol != null && !symbol.isBlank())
                .map(this::normalizeSymbol)
                .distinct()
                .toList();
        if (normalizedSymbols.isEmpty()) {
            return Map.of();
        }
        if (!config.configured()) {
            return Map.of();
        }

        return brokerSessionRepository.find(PROVIDER)
                .map(session -> fetchQuotes(session, normalizedExchange, normalizedSymbols))
                .orElseGet(Map::of);
    }

    private ZerodhaQuoteResponse fetchQuote(
            BrokerSession session,
            String exchange,
            String symbol,
            String instrumentKey
    ) {
        URI uri = UriComponentsBuilder
                .fromHttpUrl(config.apiBaseUrl() + "/quote")
                .queryParam("i", instrumentKey)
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
                return unavailable(exchange, symbol, instrumentKey, "Zerodha quote API did not return success.");
            }

            Object dataObject = response.getBody().get("data");
            if (!(dataObject instanceof Map<?, ?> data)) {
                return unavailable(exchange, symbol, instrumentKey, "Zerodha quote API did not include data.");
            }

            Object quoteObject = data.get(instrumentKey);
            if (!(quoteObject instanceof Map<?, ?> quote)) {
                return unavailable(exchange, symbol, instrumentKey, "No Zerodha quote returned for " + instrumentKey + ".");
            }

            return parseQuote(exchange, symbol, instrumentKey, quote);
        } catch (RuntimeException exception) {
            return unavailable(exchange, symbol, instrumentKey, "Zerodha quote API failed: " + exception.getMessage());
        }
    }

    private Map<String, ZerodhaQuoteResponse> fetchQuotes(
            BrokerSession session,
            String exchange,
            List<String> symbols
    ) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(config.apiBaseUrl() + "/quote");
        for (String symbol : symbols) {
            builder.queryParam("i", exchange + ":" + symbol);
        }
        URI uri = builder.build().encode().toUri();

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
                return Map.of();
            }

            Object dataObject = response.getBody().get("data");
            if (!(dataObject instanceof Map<?, ?> data)) {
                return Map.of();
            }

            Map<String, ZerodhaQuoteResponse> quotes = new LinkedHashMap<>();
            for (String symbol : symbols) {
                String instrumentKey = exchange + ":" + symbol;
                Object quoteObject = data.get(instrumentKey);
                if (quoteObject instanceof Map<?, ?> quote) {
                    ZerodhaQuoteResponse parsed = parseQuote(exchange, symbol, instrumentKey, quote);
                    if ("success".equalsIgnoreCase(parsed.status())) {
                        quotes.put(symbol, parsed);
                    }
                }
            }
            return quotes;
        } catch (RuntimeException exception) {
            return Map.of();
        }
    }

    private ZerodhaQuoteResponse parseQuote(String exchange, String symbol, String instrumentKey, Map<?, ?> quote) {
        Object ohlcObject = quote.get("ohlc");
        Map<?, ?> ohlc = ohlcObject instanceof Map<?, ?> map ? map : Map.of();
        Object depthObject = quote.get("depth");
        Map<?, ?> depth = depthObject instanceof Map<?, ?> map ? map : Map.of();

        return new ZerodhaQuoteResponse(
                PROVIDER,
                exchange,
                symbol,
                instrumentKey,
                wholeNumber(quote.get("instrument_token")),
                "success",
                "Live Zerodha quote fetched.",
                "live",
                decimal(quote.get("last_price")),
                decimal(ohlc.get("open")),
                decimal(ohlc.get("high")),
                decimal(ohlc.get("low")),
                decimal(ohlc.get("close")),
                wholeNumber(quote.get("volume")),
                wholeNumber(quote.get("last_quantity")),
                decimal(quote.get("average_price")),
                wholeNumber(quote.get("buy_quantity")),
                wholeNumber(quote.get("sell_quantity")),
                decimal(quote.get("net_change")),
                decimal(quote.get("lower_circuit_limit")),
                decimal(quote.get("upper_circuit_limit")),
                wholeNumber(quote.get("oi")),
                wholeNumber(quote.get("oi_day_high")),
                wholeNumber(quote.get("oi_day_low")),
                timestamp(quote.get("timestamp")),
                timestamp(quote.get("last_trade_time")),
                depthLevels(depth.get("buy")),
                depthLevels(depth.get("sell"))
        );
    }

    private ZerodhaQuoteResponse unavailable(String exchange, String symbol, String instrumentKey, String message) {
        return new ZerodhaQuoteResponse(
                PROVIDER,
                exchange,
                symbol,
                instrumentKey,
                null,
                "unavailable",
                message,
                "unavailable",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                List.of()
        );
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

    private Double decimal(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private Long wholeNumber(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private OffsetDateTime timestamp(Object value) {
        if (value == null) {
            return null;
        }
        try {
            LocalDateTime localDateTime = LocalDateTime.parse(
                    String.valueOf(value),
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            );
            return localDateTime.atZone(ZoneId.of("Asia/Kolkata")).toOffsetDateTime();
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<ZerodhaQuoteResponse.DepthLevel> depthLevels(Object value) {
        if (!(value instanceof List<?> rows)) {
            return List.of();
        }
        List<ZerodhaQuoteResponse.DepthLevel> levels = new ArrayList<>();
        for (Object row : rows) {
            if (row instanceof Map<?, ?> map && levels.size() < 5) {
                levels.add(new ZerodhaQuoteResponse.DepthLevel(
                        decimal(map.get("price")),
                        wholeNumber(map.get("quantity")),
                        wholeNumber(map.get("orders"))
                ));
            }
        }
        return levels;
    }
}
