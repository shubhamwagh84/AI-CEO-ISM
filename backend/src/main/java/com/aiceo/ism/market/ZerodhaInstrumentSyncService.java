package com.aiceo.ism.market;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class ZerodhaInstrumentSyncService {
    private static final String PROVIDER = "zerodha";

    private final ZerodhaAuthConfig config;
    private final BrokerSessionRepository brokerSessionRepository;
    private final ZerodhaInstrumentRepository instrumentRepository;
    private final ZerodhaApiThrottle apiThrottle;
    private final RestTemplate restTemplate = new RestTemplate();

    public ZerodhaInstrumentSyncService(
            ZerodhaAuthConfig config,
            BrokerSessionRepository brokerSessionRepository,
            ZerodhaInstrumentRepository instrumentRepository,
            ZerodhaApiThrottle apiThrottle
    ) {
        this.config = config;
        this.brokerSessionRepository = brokerSessionRepository;
        this.instrumentRepository = instrumentRepository;
        this.apiThrottle = apiThrottle;
    }

    public ZerodhaInstrumentSyncResponse sync(String exchange) {
        String normalizedExchange = normalizeExchange(exchange);
        if (!config.configured()) {
            return response("unavailable", normalizedExchange, 0, "Zerodha config is missing.");
        }

        return brokerSessionRepository.find(PROVIDER)
                .map(session -> sync(session, normalizedExchange))
                .orElseGet(() -> response("unavailable", normalizedExchange, 0, "Zerodha access token is not stored yet."));
    }

    public ZerodhaInstrumentSyncResponse status(String exchange) {
        String normalizedExchange = normalizeExchange(exchange);
        int count = instrumentRepository.count(normalizedExchange);
        OffsetDateTime syncedAt = instrumentRepository.lastSyncedAt(normalizedExchange);
        return new ZerodhaInstrumentSyncResponse(
                count > 0 ? "ready" : "empty",
                normalizedExchange,
                count,
                count > 0 ? "Instrument master is available locally." : "Instrument master has not been synced yet.",
                syncedAt
        );
    }

    private ZerodhaInstrumentSyncResponse sync(BrokerSession session, String exchange) {
        URI uri = UriComponentsBuilder
                .fromHttpUrl(config.apiBaseUrl() + "/instruments/" + exchange)
                .build()
                .toUri();
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Kite-Version", "3");
        headers.set("Authorization", "token " + config.apiKey() + ":" + session.accessToken());

        try {
            ResponseEntity<String> response = apiThrottle.execute(() -> restTemplate.exchange(
                            uri,
                            HttpMethod.GET,
                            new HttpEntity<>(headers),
                            String.class
                    )
            );
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null || response.getBody().isBlank()) {
                return response("unavailable", exchange, 0, "Zerodha instruments API did not return CSV data.");
            }

            OffsetDateTime syncedAt = OffsetDateTime.now();
            List<ZerodhaInstrument> instruments = parseCsv(response.getBody(), exchange, syncedAt);
            instrumentRepository.replaceExchange(exchange, instruments);
            return response("success", exchange, instruments.size(), "Instrument master synced locally.");
        } catch (RuntimeException exception) {
            return response("unavailable", exchange, 0, "Zerodha instruments API failed: " + exception.getMessage());
        }
    }

    private List<ZerodhaInstrument> parseCsv(String csv, String exchange, OffsetDateTime syncedAt) {
        List<ZerodhaInstrument> instruments = new ArrayList<>();
        String[] lines = csv.split("\\R");
        for (int index = 1; index < lines.length; index++) {
            String line = lines[index];
            if (line == null || line.isBlank()) {
                continue;
            }
            List<String> columns = splitCsvLine(line);
            if (columns.size() < 12) {
                continue;
            }
            String rowExchange = text(columns, 11).toUpperCase();
            String symbol = text(columns, 2).toUpperCase();
            if (!rowExchange.equals(exchange) || symbol.isBlank()) {
                continue;
            }
            instruments.add(new ZerodhaInstrument(
                    rowExchange,
                    symbol,
                    wholeNumber(text(columns, 0)),
                    text(columns, 1),
                    text(columns, 3),
                    decimal(text(columns, 4)),
                    text(columns, 5),
                    decimal(text(columns, 6)),
                    decimal(text(columns, 7)),
                    (int) wholeNumber(text(columns, 8)),
                    text(columns, 9),
                    text(columns, 10),
                    syncedAt
            ));
        }
        return instruments;
    }

    private List<String> splitCsvLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < line.length(); index++) {
            char value = line.charAt(index);
            if (value == '"') {
                quoted = !quoted;
            } else if (value == ',' && !quoted) {
                values.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(value);
            }
        }
        values.add(current.toString().trim());
        return values;
    }

    private String text(List<String> values, int index) {
        return index < values.size() ? values.get(index) : "";
    }

    private String normalizeExchange(String exchange) {
        if (exchange == null || exchange.isBlank()) {
            return "NSE";
        }
        return exchange.trim().toUpperCase();
    }

    private double decimal(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private long wholeNumber(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    private ZerodhaInstrumentSyncResponse response(String status, String exchange, int count, String message) {
        return new ZerodhaInstrumentSyncResponse(status, exchange, count, message, OffsetDateTime.now());
    }
}
