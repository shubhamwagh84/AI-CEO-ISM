package com.aiceo.ism.signals;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.aiceo.ism.market.ZerodhaHistoricalCandleService;
import com.aiceo.ism.market.ZerodhaInstrument;
import com.aiceo.ism.market.ZerodhaInstrumentRepository;
import com.aiceo.ism.market.ZerodhaQuoteResponse;
import com.aiceo.ism.market.ZerodhaQuoteService;

@Service
public class InstitutionalDerivativeFlowService {
    private final ZerodhaInstrumentRepository instrumentRepository;
    private final ZerodhaQuoteService quoteService;
    private final ZerodhaHistoricalCandleService candleService;
    private final JdbcTemplate jdbcTemplate;
    private final boolean liveFetchEnabled;
    private final Map<String, InstitutionalDerivativeFlow> cache = new ConcurrentHashMap<>();

    public InstitutionalDerivativeFlowService(
            ZerodhaInstrumentRepository instrumentRepository,
            ZerodhaQuoteService quoteService,
            ZerodhaHistoricalCandleService candleService,
            JdbcTemplate jdbcTemplate,
            @Value("${app.signals.institutional.live-derivative-fetch.enabled:false}") boolean liveFetchEnabled
    ) {
        this.instrumentRepository = instrumentRepository;
        this.quoteService = quoteService;
        this.candleService = candleService;
        this.jdbcTemplate = jdbcTemplate;
        this.liveFetchEnabled = liveFetchEnabled;
    }

    @PostConstruct
    void ensureSchema() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS institutional_derivative_flow_latest (
                    symbol VARCHAR(80) PRIMARY KEY,
                    futures_symbol VARCHAR(120),
                    expiry VARCHAR(40),
                    current_futures_price DOUBLE PRECISION,
                    previous_futures_close DOUBLE PRECISION,
                    today_open_interest BIGINT,
                    open_interest_day_high BIGINT,
                    open_interest_day_low BIGINT,
                    yesterday_open_interest BIGINT,
                    open_interest_change BIGINT,
                    open_interest_change_percent DOUBLE PRECISION,
                    price_change_percent DOUBLE PRECISION,
                    futures_build_up VARCHAR(80),
                    source_status VARCHAR(60) NOT NULL,
                    evidence_json CLOB NOT NULL,
                    warnings_json CLOB NOT NULL,
                    fetched_at TIMESTAMP WITH TIME ZONE NOT NULL
                )
                """);
        jdbcTemplate.execute("ALTER TABLE institutional_derivative_flow_latest ADD COLUMN IF NOT EXISTS open_interest_day_high BIGINT");
        jdbcTemplate.execute("ALTER TABLE institutional_derivative_flow_latest ADD COLUMN IF NOT EXISTS open_interest_day_low BIGINT");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_institutional_derivative_flow_fetched ON institutional_derivative_flow_latest (fetched_at DESC)");
    }

    public InstitutionalDerivativeFlow flow(String symbol) {
        String normalized = normalize(symbol);
        if (normalized.isBlank()) {
            return unavailable("", "Symbol is blank.");
        }
        InstitutionalDerivativeFlow cached = cache.get(normalized);
        if (cached != null) {
            return cached;
        }
        InstitutionalDerivativeFlow flow = liveFetchEnabled ? fetch(normalized) : disabledFlow(normalized);
        cache.put(normalized, flow);
        if (liveFetchEnabled && !"not-applicable".equalsIgnoreCase(flow.sourceStatus())) {
            save(flow);
        }
        return flow;
    }

    private InstitutionalDerivativeFlow disabledFlow(String symbol) {
        String warning = "Live futures/OI fetch is disabled during intraday scans to protect scan speed "
                + "(app.signals.institutional.live-derivative-fetch.enabled=false).";
        InstitutionalDerivativeFlow saved = latestSaved(symbol).orElse(null);
        if (saved != null && saved.hasLiveEvidence()) {
            List<String> warnings = new ArrayList<>(saved.warnings());
            warnings.add(warning);
            return new InstitutionalDerivativeFlow(
                    saved.symbol(),
                    saved.futuresSymbol(),
                    saved.expiry(),
                    saved.currentFuturesPrice(),
                    saved.previousFuturesClose(),
                    saved.todayOpenInterest(),
                    saved.openInterestDayHigh(),
                    saved.openInterestDayLow(),
                    saved.yesterdayOpenInterest(),
                    saved.openInterestChange(),
                    saved.openInterestChangePercent(),
                    saved.priceChangePercent(),
                    saved.futuresBuildUp(),
                    "stale-zerodha-oi",
                    saved.evidence(),
                    warnings,
                    saved.fetchedAt()
            );
        }
        return unavailable(symbol, warning);
    }

    private InstitutionalDerivativeFlow fetch(String symbol) {
        Optional<ZerodhaInstrument> future = instrumentRepository.nearestFutureForSymbol(symbol);
        if (future.isEmpty()) {
            boolean nfoMissing = instrumentRepository.count("NFO") <= 0;
            String message = nfoMissing
                    ? "Local Zerodha NFO instrument master is not synced. Sync NFO instruments from Settings before applying futures OI scoring for " + symbol + "."
                    : "No active NFO futures contract found for " + symbol + ". F&O/OI scoring is skipped.";
            return new InstitutionalDerivativeFlow(
                    symbol,
                    "",
                    "",
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "",
                    "not-applicable",
                    List.of(message),
                    List.of(),
                    OffsetDateTime.now()
            );
        }

        ZerodhaInstrument instrument = future.get();
        ZerodhaQuoteResponse quote = quoteService.quote(instrument.tradingsymbol(), "NFO");
        if (!"success".equalsIgnoreCase(quote.status()) || quote.openInterest() == null || quote.openInterest() <= 0) {
            return withFallback(symbol, instrument, "Zerodha futures quote did not return usable OI.");
        }

        OffsetDateTime now = quote.timestamp() == null ? OffsetDateTime.now() : quote.timestamp();
        ZerodhaHistoricalCandleService.OiCandleResult oiResult = candleService.dailyOiCandleResult(instrument.instrumentToken(), now);
        List<ZerodhaHistoricalCandleService.OiCandle> oiCandles = oiResult.candles();
        Optional<ZerodhaHistoricalCandleService.OiCandle> previous = previousOiCandle(oiCandles, now.toLocalDate());
        if (previous.isEmpty() || previous.get().openInterest() <= 0) {
            ZerodhaHistoricalCandleService.OiCandleResult continuousOiResult = candleService.dailyOiCandleResult(instrument.instrumentToken(), now, true);
            Optional<ZerodhaHistoricalCandleService.OiCandle> continuousPrevious = previousOiCandle(continuousOiResult.candles(), now.toLocalDate());
            if (continuousPrevious.isPresent() && continuousPrevious.get().openInterest() > 0) {
                oiResult = continuousOiResult.hasWarning()
                        ? continuousOiResult
                        : new ZerodhaHistoricalCandleService.OiCandleResult(
                                continuousOiResult.candles(),
                                "Used continuous futures daily OI fallback because direct historical OI did not include a previous trading-day candle."
                        );
                oiCandles = continuousOiResult.candles();
                previous = continuousPrevious;
            }
        }
        if (previous.isEmpty() || previous.get().openInterest() <= 0) {
            String detail = oiResult.hasWarning()
                    ? " Detail: " + oiResult.warning()
                    : " Historical OI candles returned: " + oiCandles.size() + ".";
            return partialLive(symbol, instrument, quote, "Historical futures OI did not include a previous trading-day close, so OI change and build-up type were not calculated." + detail);
        }

        double currentPrice = quote.lastPrice() == null ? 0 : quote.lastPrice();
        double previousClose = quote.close() == null || quote.close() <= 0 ? previous.get().close() : quote.close();
        long todayOi = quote.openInterest();
        long yesterdayOi = previous.get().openInterest();
        long oiChange = todayOi - yesterdayOi;
        double oiChangePercent = percent(oiChange, yesterdayOi);
        double priceChangePercent = percent(currentPrice - previousClose, previousClose);
        String buildUp = buildUp(priceChangePercent, oiChangePercent);

        List<String> evidence = new ArrayList<>();
        evidence.add("Futures contract: NFO:" + instrument.tradingsymbol());
        evidence.add("Futures expiry: " + clean(instrument.expiry()));
        evidence.add("Current futures price: Rs " + round(currentPrice));
        evidence.add("Previous futures close: Rs " + round(previousClose));
        evidence.add("Today OI: " + formatOi(todayOi));
        if (quote.openInterestDayHigh() != null) {
            evidence.add("OI day high: " + formatOi(quote.openInterestDayHigh()));
        }
        if (quote.openInterestDayLow() != null) {
            evidence.add("OI day low: " + formatOi(quote.openInterestDayLow()));
        }
        evidence.add("Previous trading-day OI: " + formatOi(yesterdayOi));
        evidence.add("OI change: " + signedOi(oiChange));
        evidence.add("OI change %: " + signed(round(oiChangePercent)) + "%");
        evidence.add("Futures price change %: " + signed(round(priceChangePercent)) + "%");
        evidence.add("Futures build-up: " + buildUp);

        return new InstitutionalDerivativeFlow(
                symbol,
                instrument.tradingsymbol(),
                clean(instrument.expiry()),
                currentPrice,
                previousClose,
                todayOi,
                quote.openInterestDayHigh(),
                quote.openInterestDayLow(),
                yesterdayOi,
                oiChange,
                round(oiChangePercent),
                round(priceChangePercent),
                buildUp,
                "live-zerodha-oi",
                evidence,
                List.of(),
                OffsetDateTime.now()
        );
    }

    private Optional<ZerodhaHistoricalCandleService.OiCandle> previousOiCandle(
            List<ZerodhaHistoricalCandleService.OiCandle> candles,
            LocalDate today
    ) {
        return candles.stream()
                .filter(candle -> candle.date() != null && candle.date().isBefore(today))
                .max(Comparator.comparing(ZerodhaHistoricalCandleService.OiCandle::date));
    }

    private InstitutionalDerivativeFlow withFallback(String symbol, ZerodhaInstrument instrument, String warning) {
        InstitutionalDerivativeFlow saved = latestSaved(symbol).orElse(null);
        if (saved != null && saved.hasLiveEvidence()) {
            List<String> warnings = new ArrayList<>(saved.warnings());
            warnings.add(warning + " Using latest saved derivative-flow evidence.");
            return new InstitutionalDerivativeFlow(
                    saved.symbol(),
                    saved.futuresSymbol(),
                    saved.expiry(),
                    saved.currentFuturesPrice(),
                    saved.previousFuturesClose(),
                    saved.todayOpenInterest(),
                    saved.openInterestDayHigh(),
                    saved.openInterestDayLow(),
                    saved.yesterdayOpenInterest(),
                    saved.openInterestChange(),
                    saved.openInterestChangePercent(),
                    saved.priceChangePercent(),
                    saved.futuresBuildUp(),
                    "stale-zerodha-oi",
                    saved.evidence(),
                    warnings,
                    saved.fetchedAt()
            );
        }
        return new InstitutionalDerivativeFlow(
                symbol,
                instrument.tradingsymbol(),
                clean(instrument.expiry()),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "",
                "unavailable",
                List.of("Futures contract: NFO:" + instrument.tradingsymbol()),
                List.of(warning),
                OffsetDateTime.now()
        );
    }

    private InstitutionalDerivativeFlow partialLive(
            String symbol,
            ZerodhaInstrument instrument,
            ZerodhaQuoteResponse quote,
            String warning
    ) {
        double currentPrice = quote.lastPrice() == null ? 0 : quote.lastPrice();
        Long todayOi = quote.openInterest();
        List<String> evidence = new ArrayList<>();
        evidence.add("Futures contract: NFO:" + instrument.tradingsymbol());
        evidence.add("Futures expiry: " + clean(instrument.expiry()));
        evidence.add("Current futures price: Rs " + round(currentPrice));
        evidence.add("Today OI: " + formatOi(todayOi));
        if (quote.openInterestDayHigh() != null) {
            evidence.add("OI day high: " + formatOi(quote.openInterestDayHigh()));
        }
        if (quote.openInterestDayLow() != null) {
            evidence.add("OI day low: " + formatOi(quote.openInterestDayLow()));
        }
        evidence.add("Previous trading-day OI: unavailable");
        evidence.add("OI change: unavailable");
        evidence.add("OI change %: unavailable");
        evidence.add("Futures build-up: unavailable");
        return new InstitutionalDerivativeFlow(
                symbol,
                instrument.tradingsymbol(),
                clean(instrument.expiry()),
                currentPrice,
                quote.close(),
                todayOi,
                quote.openInterestDayHigh(),
                quote.openInterestDayLow(),
                null,
                null,
                null,
                null,
                "",
                "partial-zerodha-oi",
                evidence,
                List.of(warning),
                OffsetDateTime.now()
        );
    }

    private Optional<InstitutionalDerivativeFlow> latestSaved(String symbol) {
        return jdbcTemplate.query("""
                SELECT *
                FROM institutional_derivative_flow_latest
                WHERE symbol = ?
                """, (resultSet, rowNumber) -> new InstitutionalDerivativeFlow(
                resultSet.getString("symbol"),
                resultSet.getString("futures_symbol"),
                resultSet.getString("expiry"),
                nullableDouble(resultSet, "current_futures_price"),
                nullableDouble(resultSet, "previous_futures_close"),
                nullableLong(resultSet, "today_open_interest"),
                nullableLong(resultSet, "open_interest_day_high"),
                nullableLong(resultSet, "open_interest_day_low"),
                nullableLong(resultSet, "yesterday_open_interest"),
                nullableLong(resultSet, "open_interest_change"),
                nullableDouble(resultSet, "open_interest_change_percent"),
                nullableDouble(resultSet, "price_change_percent"),
                resultSet.getString("futures_build_up"),
                resultSet.getString("source_status"),
                jsonList(resultSet.getString("evidence_json")),
                jsonList(resultSet.getString("warnings_json")),
                resultSet.getObject("fetched_at", OffsetDateTime.class)
        ), symbol).stream().findFirst();
    }

    private void save(InstitutionalDerivativeFlow flow) {
        jdbcTemplate.update("""
                MERGE INTO institutional_derivative_flow_latest (
                    symbol, futures_symbol, expiry, current_futures_price, previous_futures_close,
                    today_open_interest, open_interest_day_high, open_interest_day_low,
                    yesterday_open_interest, open_interest_change,
                    open_interest_change_percent, price_change_percent, futures_build_up,
                    source_status, evidence_json, warnings_json, fetched_at
                )
                KEY(symbol)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                flow.symbol(),
                flow.futuresSymbol(),
                flow.expiry(),
                flow.currentFuturesPrice(),
                flow.previousFuturesClose(),
                flow.todayOpenInterest(),
                flow.openInterestDayHigh(),
                flow.openInterestDayLow(),
                flow.yesterdayOpenInterest(),
                flow.openInterestChange(),
                flow.openInterestChangePercent(),
                flow.priceChangePercent(),
                flow.futuresBuildUp(),
                flow.sourceStatus(),
                json(flow.evidence()),
                json(flow.warnings()),
                flow.fetchedAt()
        );
    }

    private InstitutionalDerivativeFlow unavailable(String symbol, String warning) {
        return new InstitutionalDerivativeFlow(symbol, "", "", null, null, null, null, null, null, null, null, null, "", "unavailable", List.of(), List.of(warning), OffsetDateTime.now());
    }

    private double percent(double numerator, double denominator) {
        return denominator == 0 ? 0 : numerator / denominator * 100;
    }

    private String buildUp(double priceChangePercent, double oiChangePercent) {
        if (priceChangePercent >= 0 && oiChangePercent >= 0) {
            return "Long Build-up";
        }
        if (priceChangePercent < 0 && oiChangePercent >= 0) {
            return "Short Build-up";
        }
        if (priceChangePercent >= 0) {
            return "Short Covering";
        }
        return "Long Unwinding";
    }

    private Double nullableDouble(java.sql.ResultSet resultSet, String column) throws java.sql.SQLException {
        double value = resultSet.getDouble(column);
        return resultSet.wasNull() ? null : value;
    }

    private Long nullableLong(java.sql.ResultSet resultSet, String column) throws java.sql.SQLException {
        long value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : value;
    }

    private String json(List<String> values) {
        String escaped = values.stream()
                .map(value -> "\"" + clean(value).replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .reduce((left, right) -> left + "," + right)
                .orElse("");
        return "[" + escaped + "]";
    }

    private List<String> jsonList(String json) {
        if (json == null || json.isBlank() || "[]".equals(json.trim())) {
            return List.of();
        }
        String cleaned = json.trim();
        if (cleaned.startsWith("[") && cleaned.endsWith("]")) {
            cleaned = cleaned.substring(1, cleaned.length() - 1);
        }
        if (cleaned.isBlank()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (String item : cleaned.split("\",\"")) {
            values.add(item.replace("\"", "").replace("\\\\", "\\").replace("\\\"", "\""));
        }
        return values;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private String signed(double value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    private String signed(long value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    private String signedOi(long value) {
        return value >= 0 ? "+" + formatOi(value) : "-" + formatOi(Math.abs(value));
    }

    private String formatOi(Long value) {
        if (value == null) {
            return "unavailable";
        }
        long absolute = Math.abs(value);
        if (absolute >= 10_000_000L) {
            return round(value / 10_000_000.0) + " Cr";
        }
        if (absolute >= 100_000L) {
            return round(value / 100_000.0) + " L";
        }
        return String.valueOf(value);
    }

    private String normalize(String value) {
        return clean(value).toUpperCase(Locale.ROOT);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
