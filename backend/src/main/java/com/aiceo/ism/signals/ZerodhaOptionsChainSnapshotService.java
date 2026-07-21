package com.aiceo.ism.signals;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.aiceo.ism.market.ZerodhaInstrument;
import com.aiceo.ism.market.ZerodhaInstrumentRepository;
import com.aiceo.ism.market.ZerodhaQuoteResponse;
import com.aiceo.ism.market.ZerodhaQuoteService;

import jakarta.annotation.PostConstruct;

@Service
public class ZerodhaOptionsChainSnapshotService {
    private static final int STRIKE_WINGS = 3;
    private static final int CACHE_SECONDS = 45;
    private static final int MAX_CONTRACTS_PER_BATCH = 400;

    private final ZerodhaInstrumentRepository instrumentRepository;
    private final ZerodhaQuoteService quoteService;
    private final JdbcTemplate jdbcTemplate;
    private final Map<String, CachedSnapshot> memoryCache = new ConcurrentHashMap<>();

    public ZerodhaOptionsChainSnapshotService(
            ZerodhaInstrumentRepository instrumentRepository,
            ZerodhaQuoteService quoteService,
            JdbcTemplate jdbcTemplate
    ) {
        this.instrumentRepository = instrumentRepository;
        this.quoteService = quoteService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void ensureSchema() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS options_chain_snapshot_latest (
                    symbol VARCHAR(80) PRIMARY KEY,
                    expiry VARCHAR(40),
                    current_price DOUBLE PRECISION,
                    put_call_ratio DOUBLE PRECISION,
                    max_pain DOUBLE PRECISION,
                    call_writing_strike DOUBLE PRECISION,
                    put_writing_strike DOUBLE PRECISION,
                    support_strike DOUBLE PRECISION,
                    resistance_strike DOUBLE PRECISION,
                    call_oi_change_percent DOUBLE PRECISION,
                    put_oi_change_percent DOUBLE PRECISION,
                    unusual_activity BOOLEAN,
                    source_status VARCHAR(60) NOT NULL,
                    evidence_json CLOB NOT NULL,
                    warnings_json CLOB NOT NULL,
                    fetched_at TIMESTAMP WITH TIME ZONE NOT NULL
                )
                """);
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_options_chain_snapshot_fetched ON options_chain_snapshot_latest (fetched_at DESC)");
    }

    public OptionsChainSnapshot snapshot(String symbol, double currentPrice) {
        String normalized = normalize(symbol);
        if (normalized.isBlank()) {
            return unavailable(normalized, "Options snapshot skipped because symbol is blank.");
        }
        OffsetDateTime now = OffsetDateTime.now();
        CachedSnapshot cached = memoryCache.get(normalized);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.snapshot();
        }

        OptionsChainSnapshot snapshot = fetchLive(normalized, currentPrice);
        if (snapshot.hasLiveEvidence()) {
            save(snapshot);
            memoryCache.put(normalized, new CachedSnapshot(snapshot, now.plusSeconds(CACHE_SECONDS)));
            return snapshot;
        }
        if (snapshot.notApplicable()) {
            memoryCache.put(normalized, new CachedSnapshot(snapshot, now.plusSeconds(CACHE_SECONDS)));
            return snapshot;
        }
        Optional<OptionsChainSnapshot> stored = latest(normalized);
        if (stored.isPresent()) {
            OptionsChainSnapshot stale = withStatus(stored.get(), "stale-zerodha-options",
                    "Live Zerodha option-chain fetch failed; using latest saved option snapshot.");
            memoryCache.put(normalized, new CachedSnapshot(stale, now.plusSeconds(CACHE_SECONDS)));
            return stale;
        }
        return snapshot;
    }

    private OptionsChainSnapshot fetchLive(String symbol, double currentPrice) {
        SelectedContracts selected = selectContracts(symbol, currentPrice);
        if (selected.notApplicableMessage() != null) {
            return new OptionsChainSnapshot(symbol, "", currentPrice, null, null, null, null, null, null,
                    null, null, false, "not-applicable",
                    List.of(selected.notApplicableMessage()),
                    List.of(), OffsetDateTime.now());
        }

        Map<String, ZerodhaQuoteResponse> quotes = quoteService.quotes(
                selected.contracts().stream().map(ZerodhaInstrument::tradingsymbol).toList(),
                "NFO"
        );
        if (quotes.isEmpty()) {
            return unavailable(symbol, "Zerodha option quote API returned no quotes for " + symbol + ".");
        }
        return buildSnapshot(symbol, currentPrice, selected.expiry(), selected.contracts(), quotes);
    }

    /**
     * Pure DB/in-memory contract selection for one symbol (nearest expiry, ATM +/- strike wings) —
     * no network call. Shared by the per-symbol {@link #fetchLive} path and the batched
     * {@link #prefetch} path so both select the identical contract set.
     */
    private SelectedContracts selectContracts(String symbol, double currentPrice) {
        List<ZerodhaInstrument> allOptions = instrumentRepository.activeOptionsForSymbol(symbol);
        if (allOptions.isEmpty()) {
            boolean nfoMissing = instrumentRepository.count("NFO") <= 0;
            String message = nfoMissing
                    ? "Local Zerodha NFO instrument master is not synced. Sync NFO instruments from Settings before applying options scoring for " + symbol + "."
                    : "No active NFO option contracts found for " + symbol + ". Options scoring is skipped.";
            return new SelectedContracts("", List.of(), message);
        }

        String expiry = nearestExpiry(allOptions).orElse("");
        List<ZerodhaInstrument> expiryOptions = allOptions.stream()
                .filter(instrument -> expiry.equals(instrument.expiry()))
                .toList();
        List<Double> selectedStrikes = selectedStrikes(expiryOptions, currentPrice);
        if (selectedStrikes.isEmpty()) {
            return new SelectedContracts(expiry, List.of(), "No usable option strikes found for " + symbol + ".");
        }

        Set<String> strikeKeys = new LinkedHashSet<>(selectedStrikes.stream().map(this::strikeKey).toList());
        List<ZerodhaInstrument> selectedContracts = expiryOptions.stream()
                .filter(instrument -> strikeKeys.contains(strikeKey(instrument.strike())))
                .sorted(Comparator.comparingDouble(ZerodhaInstrument::strike).thenComparing(ZerodhaInstrument::instrumentType))
                .toList();
        return new SelectedContracts(expiry, selectedContracts, null);
    }

    /** Pure scoring math over already-fetched quotes — no network call. */
    private OptionsChainSnapshot buildSnapshot(
            String symbol,
            double currentPrice,
            String expiry,
            List<ZerodhaInstrument> selectedContracts,
            Map<String, ZerodhaQuoteResponse> quotes
    ) {
        List<OptionRow> rows = selectedContracts.stream()
                .map(instrument -> row(instrument, quotes.get(instrument.tradingsymbol())))
                .filter(row -> row.openInterest() > 0 || row.volume() > 0)
                .toList();
        if (rows.isEmpty()) {
            return unavailable(symbol, "Zerodha option quotes did not include usable OI or volume for " + symbol + ".");
        }

        long totalCallOi = rows.stream().filter(OptionRow::call).mapToLong(OptionRow::openInterest).sum();
        long totalPutOi = rows.stream().filter(OptionRow::put).mapToLong(OptionRow::openInterest).sum();
        Double pcr = totalCallOi > 0 ? round((double) totalPutOi / totalCallOi, 2) : null;
        Double callWriting = strongest(rows, true).map(OptionRow::strike).orElse(null);
        Double putWriting = strongest(rows, false).map(OptionRow::strike).orElse(null);
        Double resistance = rows.stream().filter(OptionRow::call).filter(row -> row.strike() >= currentPrice)
                .max(Comparator.comparingLong(OptionRow::openInterest)).map(OptionRow::strike).orElse(callWriting);
        Double support = rows.stream().filter(OptionRow::put).filter(row -> row.strike() <= currentPrice)
                .max(Comparator.comparingLong(OptionRow::openInterest)).map(OptionRow::strike).orElse(putWriting);
        Double maxPain = maxPain(rows);
        boolean unusual = unusual(rows);

        List<String> evidence = new ArrayList<>();
        evidence.add("Zerodha option chain: " + symbol + " expiry " + expiry + ", " + selectedContracts.size() + " contracts, " + rows.size() + " live contracts.");
        if (pcr != null) evidence.add("Put Call Ratio: " + pcr);
        if (maxPain != null) evidence.add("Max pain: " + maxPain);
        if (callWriting != null) evidence.add("Call writing strike: " + callWriting);
        if (putWriting != null) evidence.add("Put writing strike: " + putWriting);
        if (support != null) evidence.add("Options support: " + support);
        if (resistance != null) evidence.add("Options resistance: " + resistance);
        if (unusual) evidence.add("Unusual options activity: high OI and volume concentration near selected strikes");

        List<String> warnings = new ArrayList<>();
        warnings.add("Options snapshot uses live mini-chain OI around current price; exact OI change percent needs historical strike-level enrichment.");
        return new OptionsChainSnapshot(symbol, expiry, currentPrice, pcr, maxPain, callWriting, putWriting, support,
                resistance, null, null, unusual, "live-zerodha-options", evidence, warnings, OffsetDateTime.now());
    }

    /**
     * Batch-prefetches option-chain snapshots for an entire scan's shortlist in a small, fixed
     * number of bulk Zerodha quote calls (instead of one call per stock), and warms
     * {@link #memoryCache} so the later per-stock {@link #snapshot} calls made during parallel
     * agent analysis are cache hits. Best-effort: any symbol that can't be resolved here simply
     * falls back to {@link #snapshot}'s own live-fetch-or-stale path, unchanged.
     */
    public void prefetch(Map<String, Double> currentPriceBySymbol) {
        OffsetDateTime now = OffsetDateTime.now();
        Map<String, Double> prices = new LinkedHashMap<>();
        currentPriceBySymbol.forEach((symbol, price) -> {
            String normalized = normalize(symbol);
            if (!normalized.isBlank() && price != null && price > 0 && !cacheFresh(normalized, now)) {
                prices.put(normalized, price);
            }
        });
        if (prices.isEmpty()) {
            return;
        }

        Map<String, SelectedContracts> perSymbol = new LinkedHashMap<>();
        List<String> allTradingSymbols = new ArrayList<>();
        prices.forEach((symbol, price) -> {
            SelectedContracts selected = selectContracts(symbol, price);
            perSymbol.put(symbol, selected);
            if (selected.notApplicableMessage() == null) {
                allTradingSymbols.addAll(selected.contracts().stream().map(ZerodhaInstrument::tradingsymbol).toList());
            }
        });
        if (allTradingSymbols.isEmpty()) {
            return;
        }

        Map<String, ZerodhaQuoteResponse> allQuotes = new LinkedHashMap<>();
        for (List<String> chunk : partition(allTradingSymbols, MAX_CONTRACTS_PER_BATCH)) {
            allQuotes.putAll(quoteService.quotes(chunk, "NFO"));
        }

        perSymbol.forEach((symbol, selected) -> {
            if (selected.notApplicableMessage() != null) {
                return;
            }
            OptionsChainSnapshot snapshot = buildSnapshot(symbol, prices.get(symbol), selected.expiry(), selected.contracts(), allQuotes);
            if (snapshot.hasLiveEvidence()) {
                save(snapshot);
                memoryCache.put(symbol, new CachedSnapshot(snapshot, now.plusSeconds(CACHE_SECONDS)));
            }
        });
    }

    private boolean cacheFresh(String symbol, OffsetDateTime now) {
        CachedSnapshot cached = memoryCache.get(symbol);
        return cached != null && cached.expiresAt().isAfter(now);
    }

    private List<List<String>> partition(List<String> values, int chunkSize) {
        List<List<String>> chunks = new ArrayList<>();
        for (int from = 0; from < values.size(); from += chunkSize) {
            chunks.add(values.subList(from, Math.min(values.size(), from + chunkSize)));
        }
        return chunks;
    }

    private record SelectedContracts(String expiry, List<ZerodhaInstrument> contracts, String notApplicableMessage) {
    }

    private Optional<String> nearestExpiry(List<ZerodhaInstrument> instruments) {
        LocalDate today = LocalDate.now();
        return instruments.stream()
                .map(ZerodhaInstrument::expiry)
                .distinct()
                .filter(expiry -> expiryDate(expiry).map(date -> !date.isBefore(today)).orElse(false))
                .min(Comparator.comparing(expiry -> expiryDate(expiry).orElse(LocalDate.MAX)));
    }

    private List<Double> selectedStrikes(List<ZerodhaInstrument> instruments, double currentPrice) {
        List<Double> strikes = instruments.stream()
                .map(ZerodhaInstrument::strike)
                .distinct()
                .sorted()
                .toList();
        if (strikes.isEmpty()) {
            return List.of();
        }
        int atmIndex = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < strikes.size(); i++) {
            double distance = Math.abs(strikes.get(i) - currentPrice);
            if (distance < bestDistance) {
                bestDistance = distance;
                atmIndex = i;
            }
        }
        int from = Math.max(0, atmIndex - STRIKE_WINGS);
        int to = Math.min(strikes.size(), atmIndex + STRIKE_WINGS + 1);
        return strikes.subList(from, to);
    }

    private OptionRow row(ZerodhaInstrument instrument, ZerodhaQuoteResponse quote) {
        long oi = quote == null || quote.openInterest() == null ? 0 : quote.openInterest();
        long volume = quote == null || quote.volume() == null ? 0 : quote.volume();
        double ltp = quote == null || quote.lastPrice() == null ? 0 : quote.lastPrice();
        return new OptionRow(instrument.tradingsymbol(), instrument.strike(), instrument.instrumentType(), oi, volume, ltp);
    }

    private Optional<OptionRow> strongest(List<OptionRow> rows, boolean call) {
        return rows.stream()
                .filter(row -> call ? row.call() : row.put())
                .max(Comparator.comparingLong(OptionRow::openInterest).thenComparingLong(OptionRow::volume));
    }

    private Double maxPain(List<OptionRow> rows) {
        List<Double> strikes = rows.stream().map(OptionRow::strike).distinct().sorted().toList();
        if (strikes.isEmpty()) {
            return null;
        }
        return strikes.stream()
                .min(Comparator.comparingDouble(candidate -> painAt(rows, candidate)))
                .orElse(null);
    }

    private double painAt(List<OptionRow> rows, double candidateStrike) {
        double pain = 0;
        for (OptionRow row : rows) {
            if (row.call()) {
                pain += Math.max(0, candidateStrike - row.strike()) * row.openInterest();
            } else {
                pain += Math.max(0, row.strike() - candidateStrike) * row.openInterest();
            }
        }
        return pain;
    }

    private boolean unusual(List<OptionRow> rows) {
        long totalOi = rows.stream().mapToLong(OptionRow::openInterest).sum();
        long totalVolume = rows.stream().mapToLong(OptionRow::volume).sum();
        if (totalOi <= 0 || totalVolume <= 0) {
            return false;
        }
        long maxOi = rows.stream().mapToLong(OptionRow::openInterest).max().orElse(0);
        long maxVolume = rows.stream().mapToLong(OptionRow::volume).max().orElse(0);
        return maxOi >= totalOi * 0.35 || maxVolume >= totalVolume * 0.35;
    }

    private void save(OptionsChainSnapshot snapshot) {
        jdbcTemplate.update("""
                MERGE INTO options_chain_snapshot_latest (
                    symbol, expiry, current_price, put_call_ratio, max_pain, call_writing_strike,
                    put_writing_strike, support_strike, resistance_strike, call_oi_change_percent,
                    put_oi_change_percent, unusual_activity, source_status, evidence_json, warnings_json, fetched_at
                ) KEY(symbol) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                snapshot.symbol(), snapshot.expiry(), snapshot.currentPrice(), snapshot.putCallRatio(),
                snapshot.maxPain(), snapshot.callWritingStrike(), snapshot.putWritingStrike(),
                snapshot.supportStrike(), snapshot.resistanceStrike(), snapshot.callOiChangePercent(),
                snapshot.putOiChangePercent(), Boolean.TRUE.equals(snapshot.unusualActivity()),
                snapshot.sourceStatus(), json(snapshot.evidence()), json(snapshot.warnings()), snapshot.fetchedAt());
    }

    private Optional<OptionsChainSnapshot> latest(String symbol) {
        return jdbcTemplate.query("""
                SELECT symbol, expiry, current_price, put_call_ratio, max_pain, call_writing_strike,
                       put_writing_strike, support_strike, resistance_strike, call_oi_change_percent,
                       put_oi_change_percent, unusual_activity, source_status, evidence_json, warnings_json, fetched_at
                FROM options_chain_snapshot_latest
                WHERE symbol = ?
                """, (resultSet, rowNumber) -> new OptionsChainSnapshot(
                resultSet.getString("symbol"),
                resultSet.getString("expiry"),
                (Double) resultSet.getObject("current_price"),
                (Double) resultSet.getObject("put_call_ratio"),
                (Double) resultSet.getObject("max_pain"),
                (Double) resultSet.getObject("call_writing_strike"),
                (Double) resultSet.getObject("put_writing_strike"),
                (Double) resultSet.getObject("support_strike"),
                (Double) resultSet.getObject("resistance_strike"),
                (Double) resultSet.getObject("call_oi_change_percent"),
                (Double) resultSet.getObject("put_oi_change_percent"),
                resultSet.getBoolean("unusual_activity"),
                resultSet.getString("source_status"),
                jsonList(resultSet.getString("evidence_json")),
                jsonList(resultSet.getString("warnings_json")),
                resultSet.getObject("fetched_at", OffsetDateTime.class)
        ), symbol).stream().findFirst();
    }

    private OptionsChainSnapshot unavailable(String symbol, String warning) {
        return new OptionsChainSnapshot(symbol, "", null, null, null, null, null, null, null,
                null, null, false, "unavailable", List.of(), List.of(warning), OffsetDateTime.now());
    }

    private OptionsChainSnapshot withStatus(OptionsChainSnapshot snapshot, String status, String warning) {
        List<String> warnings = new ArrayList<>(snapshot.warnings());
        warnings.add(warning);
        return new OptionsChainSnapshot(snapshot.symbol(), snapshot.expiry(), snapshot.currentPrice(),
                snapshot.putCallRatio(), snapshot.maxPain(), snapshot.callWritingStrike(), snapshot.putWritingStrike(),
                snapshot.supportStrike(), snapshot.resistanceStrike(), snapshot.callOiChangePercent(),
                snapshot.putOiChangePercent(), snapshot.unusualActivity(), status, snapshot.evidence(), warnings, OffsetDateTime.now());
    }

    private Optional<LocalDate> expiryDate(String expiry) {
        if (expiry == null || expiry.isBlank()) return Optional.empty();
        try {
            return Optional.of(LocalDate.parse(expiry.trim()));
        } catch (Exception exception) {
            return Optional.empty();
        }
    }

    private String strikeKey(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private double round(double value, int places) {
        double multiplier = Math.pow(10, places);
        return Math.round(value * multiplier) / multiplier;
    }

    private String json(List<String> values) {
        return "[" + values.stream().map(value -> "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"").reduce((a, b) -> a + "," + b).orElse("") + "]";
    }

    private List<String> jsonList(String raw) {
        if (raw == null || raw.length() < 2) return List.of();
        List<String> values = new ArrayList<>();
        String body = raw.substring(1, raw.length() - 1);
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        boolean escaped = false;
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (escaped) {
                current.append(ch);
                escaped = false;
            } else if (ch == '\\') {
                escaped = true;
            } else if (ch == '"') {
                quoted = !quoted;
                if (!quoted) {
                    values.add(current.toString());
                    current.setLength(0);
                }
            } else if (quoted) {
                current.append(ch);
            }
        }
        return values;
    }

    private record CachedSnapshot(OptionsChainSnapshot snapshot, OffsetDateTime expiresAt) {
    }

    private record OptionRow(String symbol, double strike, String type, long openInterest, long volume, double lastPrice) {
        boolean call() {
            return "CE".equalsIgnoreCase(type);
        }

        boolean put() {
            return "PE".equalsIgnoreCase(type);
        }
    }
}
