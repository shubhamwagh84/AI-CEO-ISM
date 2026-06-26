package com.aiceo.ism.scan;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import com.aiceo.ism.market.LiquidStockUniverse;
import com.aiceo.ism.market.ZerodhaInstrument;
import com.aiceo.ism.market.ZerodhaInstrumentRepository;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class OfficialNiftyUniverseService {
    private static final int MIN_LIMIT = 20;
    private static final int MAX_LIMIT = 500;
    private static final String DEFAULT_NIFTY_50_URL = "https://archives.nseindia.com/content/indices/ind_nifty50list.csv";
    private static final String DEFAULT_NIFTY_100_URL = "https://archives.nseindia.com/content/indices/ind_nifty100list.csv";
    private static final String DEFAULT_NIFTY_200_URL = "https://archives.nseindia.com/content/indices/ind_nifty200list.csv";
    private static final String DEFAULT_NIFTY_500_URL = "https://archives.nseindia.com/content/indices/ind_nifty500list.csv";
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");

    private final ZerodhaInstrumentRepository instrumentRepository;
    private final StocksService stocksService;
    private final AppSettingsService appSettingsService;
    private final ConcurrentMap<IndexUniverse, CachedOfficialUniverse> cache = new ConcurrentHashMap<>();

    public OfficialNiftyUniverseService(
            ZerodhaInstrumentRepository instrumentRepository,
            StocksService stocksService,
            AppSettingsService appSettingsService
    ) {
        this.instrumentRepository = instrumentRepository;
        this.stocksService = stocksService;
        this.appSettingsService = appSettingsService;
    }

    public OfficialNiftyUniverseResult select(int requestedLimit) {
        int normalizedLimit = Math.max(MIN_LIMIT, Math.min(MAX_LIMIT, requestedLimit));
        IndexUniverse index = indexFor(normalizedLimit);
        boolean enabled = Boolean.parseBoolean(appSettingsService.textValue("scanner.index-universe.enabled", "true"));
        if (!enabled) {
            List<Stock> fallback = stocksService.listStocks(normalizedLimit);
            return fallbackResult(
                    fallback,
                    index,
                    normalizedLimit,
                    "Official Nifty universe is disabled. Falling back to configured Zerodha/NSE stock universe."
            );
        }

        String sourceUrl = sourceUrl(index);
        try {
            CachedOfficialUniverse officialUniverse = officialUniverse(index, sourceUrl);
            List<NiftyCsvRow> rows = officialUniverse.rows();
            List<Stock> stocks = officialUniverse.stocks().stream()
                    .limit(normalizedLimit)
                    .toList();
            return new OfficialNiftyUniverseResult(
                    stocks,
                    index.label(),
                    sourceUrl,
                    normalizedLimit,
                    rows.size(),
                    officialUniverse.mappedToZerodhaInstrumentMaster(),
                    officialUniverse.unmappedSymbols(),
                    true,
                    "Official " + index.label() + " source returned " + rows.size()
                            + " constituent(s); " + stocks.size()
                            + " official NSE symbol(s) selected for live intraday scoring. "
                            + "Universe cache " + officialUniverse.cacheStatus() + " for " + officialUniverse.cacheDate() + ". "
                            + officialUniverse.mappedToZerodhaInstrumentMaster() + " matched the local Zerodha instrument master; "
                            + officialUniverse.unmappedSymbols().size() + " used official CSV symbol metadata because the local instrument cache did not contain them."
            );
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Official " + index.label()
                    + " source could not be loaded from " + sourceUrl + ": " + safeMessage(exception), exception);
        }
    }

    private CachedOfficialUniverse officialUniverse(IndexUniverse index, String sourceUrl) {
        LocalDate today = LocalDate.now(MARKET_ZONE);
        CachedOfficialUniverse cached = cache.get(index);
        if (cached != null && cached.cacheDate().equals(today) && cached.sourceUrl().equals(sourceUrl)) {
            return cached.asHit();
        }
        synchronized (cache) {
            cached = cache.get(index);
            if (cached != null && cached.cacheDate().equals(today) && cached.sourceUrl().equals(sourceUrl)) {
                return cached.asHit();
            }
            String csv = fetchCsv(sourceUrl);
            List<NiftyCsvRow> rows = parseRows(csv);
            CachedStockUniverse stockUniverse = stockUniverse(rows);
            CachedOfficialUniverse refreshed = new CachedOfficialUniverse(
                    index,
                    sourceUrl,
                    today,
                    rows,
                    stockUniverse.stocks(),
                    stockUniverse.unmappedSymbols(),
                    stockUniverse.mappedToZerodhaInstrumentMaster(),
                    "refreshed"
            );
            cache.put(index, refreshed);
            return refreshed;
        }
    }

    private CachedStockUniverse stockUniverse(List<NiftyCsvRow> rows) {
        List<String> unmapped = new ArrayList<>();
        List<Stock> stocks = new ArrayList<>();
        int mappedToZerodhaInstrumentMaster = 0;
        for (NiftyCsvRow row : rows) {
            ZerodhaInstrument instrument = instrumentRepository.find("NSE", row.symbol()).orElse(null);
            if (instrument == null) {
                unmapped.add(row.symbol());
                stocks.add(toStock(row));
            } else {
                mappedToZerodhaInstrumentMaster++;
                stocks.add(toStock(row, instrument));
            }
        }
        return new CachedStockUniverse(stocks, unmapped, mappedToZerodhaInstrumentMaster);
    }

    private OfficialNiftyUniverseResult fallbackResult(
            List<Stock> fallback,
            IndexUniverse index,
            int normalizedLimit,
            String reason
    ) {
        List<Stock> stocks = fallback.stream().limit(normalizedLimit).toList();
        return new OfficialNiftyUniverseResult(
                stocks,
                index.label(),
                sourceUrl(index),
                normalizedLimit,
                0,
                stocks.size(),
                List.of(),
                false,
                reason + " Selected " + stocks.size() + " fallback stock(s)."
        );
    }

    private String fetchCsv(String sourceUrl) {
        RestTemplate restTemplate = restTemplate();
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.valueOf("text/csv"), MediaType.TEXT_PLAIN, MediaType.ALL));
        headers.set(HttpHeaders.USER_AGENT, "Mozilla/5.0 AI-CEO-ISM intraday scanner");
        HttpEntity<Void> request = new HttpEntity<>(headers);
        ResponseEntity<byte[]> response = restTemplate.exchange(sourceUrl, HttpMethod.GET, request, byte[].class);
        byte[] body = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful() || body == null || body.length == 0) {
            throw new IllegalStateException("empty or non-success response from official index source");
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    private RestTemplate restTemplate() {
        int timeoutSeconds = Math.max(3, appSettingsService.intValue("scanner.index-universe.http-timeout-seconds", 20));
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        requestFactory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        return new RestTemplate(requestFactory);
    }

    private List<NiftyCsvRow> parseRows(String csv) {
        List<String> lines = csv.lines()
                .filter(line -> !line.isBlank())
                .toList();
        if (lines.isEmpty()) {
            return List.of();
        }
        List<String> header = parseCsvLine(lines.get(0));
        int symbolIndex = columnIndex(header, "Symbol");
        int companyIndex = columnIndex(header, "Company Name");
        int industryIndex = columnIndex(header, "Industry");
        if (symbolIndex < 0) {
            throw new IllegalStateException("official index CSV does not contain Symbol column");
        }
        Map<String, NiftyCsvRow> rowsBySymbol = new LinkedHashMap<>();
        for (int index = 1; index < lines.size(); index++) {
            List<String> columns = parseCsvLine(lines.get(index));
            String symbol = column(columns, symbolIndex).toUpperCase(Locale.ROOT);
            if (symbol.isBlank()) {
                continue;
            }
            rowsBySymbol.putIfAbsent(symbol, new NiftyCsvRow(
                    symbol,
                    column(columns, companyIndex),
                    column(columns, industryIndex)
            ));
        }
        return new ArrayList<>(rowsBySymbol.values());
    }

    private List<String> parseCsvLine(String line) {
        List<String> values = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < line.length(); index++) {
            char character = line.charAt(index);
            if (character == '"') {
                if (quoted && index + 1 < line.length() && line.charAt(index + 1) == '"') {
                    current.append('"');
                    index++;
                } else {
                    quoted = !quoted;
                }
            } else if (character == ',' && !quoted) {
                values.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(character);
            }
        }
        values.add(current.toString().trim());
        return values;
    }

    private int columnIndex(List<String> header, String name) {
        for (int index = 0; index < header.size(); index++) {
            if (name.equalsIgnoreCase(header.get(index).trim())) {
                return index;
            }
        }
        return -1;
    }

    private String column(List<String> columns, int index) {
        if (index < 0 || index >= columns.size()) {
            return "";
        }
        return columns.get(index).trim();
    }

    private Stock toStock(NiftyCsvRow row, ZerodhaInstrument instrument) {
        String companyName = !row.companyName().isBlank() ? row.companyName() : instrument.name();
        String sector = !row.industry().isBlank() ? row.industry() : LiquidStockUniverse.sector(row.symbol());
        return new Stock(row.symbol(), companyName, sector, "NSE");
    }

    private Stock toStock(NiftyCsvRow row) {
        String companyName = !row.companyName().isBlank() ? row.companyName() : row.symbol();
        String sector = !row.industry().isBlank() ? row.industry() : LiquidStockUniverse.sector(row.symbol());
        return new Stock(row.symbol(), companyName, sector, "NSE");
    }

    private IndexUniverse indexFor(int requestedLimit) {
        if (requestedLimit <= 50) {
            return IndexUniverse.NIFTY_50;
        }
        if (requestedLimit <= 100) {
            return IndexUniverse.NIFTY_100;
        }
        if (requestedLimit <= 200) {
            return IndexUniverse.NIFTY_200;
        }
        return IndexUniverse.NIFTY_500;
    }

    private String sourceUrl(IndexUniverse index) {
        return switch (index) {
            case NIFTY_50 -> appSettingsService.textValue("scanner.index-universe.nifty50-url", DEFAULT_NIFTY_50_URL);
            case NIFTY_100 -> appSettingsService.textValue("scanner.index-universe.nifty100-url", DEFAULT_NIFTY_100_URL);
            case NIFTY_200 -> appSettingsService.textValue("scanner.index-universe.nifty200-url", DEFAULT_NIFTY_200_URL);
            case NIFTY_500 -> appSettingsService.textValue("scanner.index-universe.nifty500-url", DEFAULT_NIFTY_500_URL);
        };
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    private enum IndexUniverse {
        NIFTY_50("Nifty 50"),
        NIFTY_100("Nifty 100"),
        NIFTY_200("Nifty 200"),
        NIFTY_500("Nifty 500");

        private final String label;

        IndexUniverse(String label) {
            this.label = label;
        }

        private String label() {
            return label;
        }
    }

    private record NiftyCsvRow(String symbol, String companyName, String industry) {
    }

    private record CachedOfficialUniverse(
            IndexUniverse index,
            String sourceUrl,
            LocalDate cacheDate,
            List<NiftyCsvRow> rows,
            List<Stock> stocks,
            List<String> unmappedSymbols,
            int mappedToZerodhaInstrumentMaster,
            String cacheStatus
    ) {
        private CachedOfficialUniverse {
            rows = List.copyOf(rows);
            stocks = List.copyOf(stocks);
            unmappedSymbols = List.copyOf(unmappedSymbols);
        }

        private CachedOfficialUniverse asHit() {
            return new CachedOfficialUniverse(
                    index,
                    sourceUrl,
                    cacheDate,
                    rows,
                    stocks,
                    unmappedSymbols,
                    mappedToZerodhaInstrumentMaster,
                    "hit"
            );
        }
    }

    private record CachedStockUniverse(
            List<Stock> stocks,
            List<String> unmappedSymbols,
            int mappedToZerodhaInstrumentMaster
    ) {
        private CachedStockUniverse {
            stocks = List.copyOf(stocks);
            unmappedSymbols = List.copyOf(unmappedSymbols);
        }
    }
}
