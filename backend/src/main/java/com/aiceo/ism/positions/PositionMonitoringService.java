package com.aiceo.ism.positions;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.AgentSummary;
import com.aiceo.ism.agents.MarketContextAgent;
import com.aiceo.ism.agents.IntradayAgentContext;
import com.aiceo.ism.agents.RiskManagementAgent;
import com.aiceo.ism.agents.TechnicalAnalysisAgent;
import com.aiceo.ism.agents.VolumeLiquidityAgent;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.BullishProbabilityCalculator;
import com.aiceo.ism.market.IntradayIndicatorCalculator;
import com.aiceo.ism.market.IntradayIndicatorSnapshot;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.DelegatingMarketDataProvider;
import com.aiceo.ism.market.TechnicalSignalCalculator;
import com.aiceo.ism.market.VolumeSignalCalculator;
import com.aiceo.ism.market.ZerodhaHistoricalCandleService;
import com.aiceo.ism.market.ZerodhaQuoteResponse;
import com.aiceo.ism.market.ZerodhaQuoteService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StockCandle;
import com.aiceo.ism.stocks.StockCandlesResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class PositionMonitoringService {
    private static final String OPEN = "OPEN";
    private static final String CLOSED = "CLOSED";
    private static final String HOLD = "HOLD";
    private static final String BOOK_PROFIT = "BOOK_PROFIT";
    private static final String TRAIL_STOP = "TRAIL_STOP";
    private static final String EXIT = "EXIT";
    private static final String CUT_LOSS = "CUT_LOSS";
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final MarketDataProvider marketDataProvider;
    private final DelegatingMarketDataProvider delegatingMarketDataProvider;
    private final MarketContextAgent marketContextAgent;
    private final VolumeLiquidityAgent volumeLiquidityAgent;
    private final TechnicalAnalysisAgent technicalAnalysisAgent;
    private final RiskManagementAgent riskManagementAgent;
    private final ZerodhaQuoteService zerodhaQuoteService;
    private final ZerodhaHistoricalCandleService zerodhaHistoricalCandleService;
    private final IntradayIndicatorCalculator intradayIndicatorCalculator;
    private final int reviewParallelism;
    private final double manualEntryMaxLivePriceDriftPercent;
    private final Duration reviewDelay;

    public PositionMonitoringService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            MarketDataProvider marketDataProvider,
            DelegatingMarketDataProvider delegatingMarketDataProvider,
            MarketContextAgent marketContextAgent,
            VolumeLiquidityAgent volumeLiquidityAgent,
            TechnicalAnalysisAgent technicalAnalysisAgent,
            RiskManagementAgent riskManagementAgent,
            ZerodhaQuoteService zerodhaQuoteService,
            ZerodhaHistoricalCandleService zerodhaHistoricalCandleService,
            IntradayIndicatorCalculator intradayIndicatorCalculator,
            @Value("${app.positions.review-parallelism:3}") int reviewParallelism,
            @Value("${app.positions.review-fixed-delay-ms:50000}") long reviewFixedDelayMs,
            @Value("${app.positions.manual-entry.max-live-price-drift-percent:2.0}") double manualEntryMaxLivePriceDriftPercent
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.marketDataProvider = marketDataProvider;
        this.delegatingMarketDataProvider = delegatingMarketDataProvider;
        this.marketContextAgent = marketContextAgent;
        this.volumeLiquidityAgent = volumeLiquidityAgent;
        this.technicalAnalysisAgent = technicalAnalysisAgent;
        this.riskManagementAgent = riskManagementAgent;
        this.zerodhaQuoteService = zerodhaQuoteService;
        this.zerodhaHistoricalCandleService = zerodhaHistoricalCandleService;
        this.intradayIndicatorCalculator = intradayIndicatorCalculator;
        this.reviewParallelism = Math.max(1, reviewParallelism);
        this.reviewDelay = Duration.ofMillis(Math.max(10000, reviewFixedDelayMs));
        this.manualEntryMaxLivePriceDriftPercent = Math.max(0.1, manualEntryMaxLivePriceDriftPercent);
    }

    @PostConstruct
    void ensureSchema() {
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS exchange VARCHAR(20) DEFAULT 'NSE'");
        jdbcTemplate.execute("UPDATE open_positions SET exchange = 'NSE' WHERE exchange IS NULL OR exchange = ''");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP WITH TIME ZONE");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS last_error CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ALTER COLUMN scan_id SET NULL");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS bullish_probability_json CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS prev_snapshot_json CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS intraday_health_json CLOB");
        jdbcTemplate.execute("ALTER TABLE open_positions ADD COLUMN IF NOT EXISTS daily_volume_profile_json CLOB");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS position_minute_snapshots (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    position_id BIGINT NOT NULL,
                    symbol VARCHAR(40) NOT NULL,
                    exchange VARCHAR(20) NOT NULL,
                    side VARCHAR(20) NOT NULL,
                    snapshot_minute TIMESTAMP WITH TIME ZONE NOT NULL,
                    last_price DOUBLE PRECISION NOT NULL,
                    open_price DOUBLE PRECISION,
                    high_price DOUBLE PRECISION,
                    low_price DOUBLE PRECISION,
                    previous_close DOUBLE PRECISION,
                    volume BIGINT,
                    average_price DOUBLE PRECISION,
                    buy_quantity BIGINT,
                    sell_quantity BIGINT,
                    open_interest BIGINT,
                    quote_timestamp TIMESTAMP WITH TIME ZONE,
                    source_status VARCHAR(60) NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    CONSTRAINT fk_position_minute_snapshots_position
                        FOREIGN KEY (position_id) REFERENCES open_positions(id)
                        ON DELETE CASCADE,
                    CONSTRAINT uq_position_minute_snapshot
                        UNIQUE (position_id, snapshot_minute)
                )
                """);
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_position_minute_snapshots_position_time ON position_minute_snapshots (position_id, snapshot_minute DESC)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_position_minute_snapshots_symbol_time ON position_minute_snapshots (symbol, snapshot_minute DESC)");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS position_intraday_candles (
                    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                    position_id BIGINT NOT NULL,
                    symbol VARCHAR(40) NOT NULL,
                    exchange VARCHAR(20) NOT NULL,
                    candle_time TIMESTAMP WITH TIME ZONE NOT NULL,
                    open_price DOUBLE PRECISION NOT NULL,
                    high_price DOUBLE PRECISION NOT NULL,
                    low_price DOUBLE PRECISION NOT NULL,
                    close_price DOUBLE PRECISION NOT NULL,
                    volume BIGINT NOT NULL,
                    source_status VARCHAR(60) NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    CONSTRAINT fk_position_intraday_candles_position
                        FOREIGN KEY (position_id) REFERENCES open_positions(id)
                        ON DELETE CASCADE,
                    CONSTRAINT uq_position_intraday_candle
                        UNIQUE (position_id, candle_time)
                )
                """);
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_position_intraday_candles_position_time ON position_intraday_candles (position_id, candle_time ASC)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_position_intraday_candles_symbol_time ON position_intraday_candles (symbol, candle_time DESC)");
    }

    public List<OpenPositionItem> list(String status) {
        if (status == null || status.isBlank() || "OPEN".equalsIgnoreCase(status)) {
            return jdbcTemplate.query("""
                    SELECT * FROM open_positions
                    WHERE status = ?
                    ORDER BY opened_at ASC, id ASC
                    """, (resultSet, rowNumber) -> map(resultSet), OPEN);
        }
        if ("ALL".equalsIgnoreCase(status)) {
            return jdbcTemplate.query("""
                    SELECT * FROM open_positions
                    ORDER BY opened_at ASC, id ASC
                    """, (resultSet, rowNumber) -> map(resultSet));
        }
        return jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ?
                ORDER BY opened_at ASC, id ASC
                """, (resultSet, rowNumber) -> map(resultSet), status.toUpperCase());
    }

    public OpenPositionItem open(OpenPositionRequest request) {
        OffsetDateTime now = OffsetDateTime.now();
        ManualEntryValidation manualValidation = validateManualEntry(request);
        double entryPrice = manualValidation.entryPrice();
        List<String> evidence = new ArrayList<>(List.of(
                request.scanIdOrNull() == null
                        ? "Position opened manually from the Positions page."
                        : "Position opened from CEO opportunity rank " + request.originRank(),
                "User executed side: " + request.side().toUpperCase(),
                "Entry price recorded at Rs " + round(entryPrice)
        ));
        if (manualValidation.livePrice() != null) {
            evidence.add("Live Zerodha quote at entry validation: Rs " + round(manualValidation.livePrice()));
            evidence.add("Entry price drift from live quote: " + round(manualValidation.driftPercent()) + "%");
        }
        List<String> warnings = new ArrayList<>(List.of("Position will be rechecked automatically about every " + reviewDelay.toSeconds() + " seconds while it remains open."));
        if (manualValidation.warning() != null && !manualValidation.warning().isBlank()) {
            warnings.add(manualValidation.warning());
        }
        String reviewEvidence = toJson(evidence);
        String reviewWarnings = toJson(warnings);
        double initialCurrentPrice = manualValidation.livePrice() == null ? entryPrice : manualValidation.livePrice();
        jdbcTemplate.update("""
                INSERT INTO open_positions (
                    scan_id, symbol, company_name, sector, exchange, side, status, quantity,
                    origin_action, origin_rank, origin_confidence,
                    entry_price, target1, target2, stop_loss,
                    current_price, pnl_percent,
                    suggestion_action, suggestion_strength, suggestion_summary,
                    review_evidence_json, review_warnings_json,
                    source_status, review_count, opened_at, last_reviewed_at, next_review_at,
                    closed_at, updated_at, last_error, intraday_health_json
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                request.scanIdOrNull(),
                request.symbol().toUpperCase(),
                request.companyName(),
                request.sector(),
                request.exchange(),
                request.side().toUpperCase(),
                OPEN,
                request.quantityOrDefault(),
                request.originAction().toUpperCase(),
                request.originRank(),
                request.originConfidence(),
                entryPrice,
                request.target1OrDefault(entryPrice),
                request.target2OrDefault(entryPrice),
                request.stopLossOrDefault(entryPrice),
                initialCurrentPrice,
                round(pnlPercent(request.side(), entryPrice, initialCurrentPrice)),
                HOLD,
                "Moderate",
                "Position opened. Awaiting first scheduled review.",
                reviewEvidence,
                reviewWarnings,
                manualValidation.livePrice() == null ? "quote-unavailable" : "live",
                0,
                now,
                null,
                nextReviewAt(now),
                null,
                now,
                null,
                null
        );
        OpenPositionItem created = findBySymbol(request.symbol()).orElseThrow(() -> new IllegalStateException("Unable to create open position."));
        backfillTodayCandles(created, OffsetDateTime.now(INDIA_ZONE));
        captureDailyVolumeProfile(created);
        review(created.id(), true);
        return find(created.id()).orElse(created);
    }

    private ManualEntryValidation validateManualEntry(OpenPositionRequest request) {
        if (request.scanIdOrNull() != null) {
            return new ManualEntryValidation(request.requiredEntryPrice(), null, 0, null);
        }
        ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(request.symbol(), request.exchange());
        if (!"success".equalsIgnoreCase(quote.status()) || quote.lastPrice() == null || quote.lastPrice() <= 0) {
            if (request.entryPrice() == null || request.entryPrice() <= 0) {
                throw new IllegalArgumentException("Entry price is blank and live Zerodha quote is unavailable, so the position cannot be opened safely.");
            }
            String message = quote.message() == null || quote.message().isBlank()
                    ? "Live Zerodha quote was unavailable at position creation."
                    : quote.message();
            return new ManualEntryValidation(
                    request.entryPrice(),
                    null,
                    0,
                    "Live quote unavailable during manual entry validation: " + message
            );
        }
        double livePrice = quote.lastPrice();
        double entryPrice = request.entryPrice() == null || request.entryPrice() <= 0 ? livePrice : request.entryPrice();
        double driftPercent = Math.abs(entryPrice - livePrice) / livePrice * 100;
        if (driftPercent > manualEntryMaxLivePriceDriftPercent) {
            throw new IllegalArgumentException(
                    "Entry price is too far from live Zerodha price. "
                            + request.exchange() + ":" + request.symbol().toUpperCase()
                            + " live price is Rs " + round(livePrice)
                            + ", entered price is Rs " + round(entryPrice)
                            + ", drift is " + round(driftPercent)
                            + "%. Maximum allowed drift is " + round(manualEntryMaxLivePriceDriftPercent) + "%."
            );
        }
        return new ManualEntryValidation(entryPrice, livePrice, driftPercent, null);
    }

    public OpenPositionItem close(long positionId) {
        OpenPositionItem item = find(positionId).orElseThrow(() -> new IllegalArgumentException("Position not found."));
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update("""
                UPDATE open_positions
                    SET status = ?, suggestion_action = ?, suggestion_strength = ?, suggestion_summary = ?,
                    review_evidence_json = ?, review_warnings_json = ?, closed_at = ?, next_review_at = NULL,
                    last_reviewed_at = ?, updated_at = ?, last_error = NULL
                WHERE id = ?
                """,
                CLOSED,
                "CLOSED",
                "Closed by user",
                "User closed this position from the Open Positions page.",
                toJson(List.of("User closed the position manually.")),
                toJson(List.of("Automatic review stopped because the position is now closed.")),
                now,
                    now,
                    now,
                    positionId
            );
        jdbcTemplate.update("DELETE FROM position_minute_snapshots WHERE position_id = ?", positionId);
        jdbcTemplate.update("DELETE FROM position_intraday_candles WHERE position_id = ?", positionId);
        return find(positionId).orElse(item);
    }

    @Scheduled(fixedDelayString = "${app.positions.review-fixed-delay-ms:50000}")
    public void reviewDuePositions() {
        reviewDueNow();
    }

    @Scheduled(fixedDelayString = "${app.positions.minute-snapshot-fixed-delay-ms:60000}")
    public void collectMinuteSnapshots() {
        OffsetDateTime now = OffsetDateTime.now(INDIA_ZONE);
        if (!isPositionSnapshotWindow(now)) {
            return;
        }
        List<OpenPositionItem> items = list(OPEN);
        if (items.isEmpty()) {
            return;
        }
        items.stream()
                .filter(item -> item.symbol() != null && !item.symbol().isBlank())
                .collect(java.util.stream.Collectors.groupingBy(OpenPositionItem::exchange))
                .forEach((exchange, exchangeItems) -> {
                    List<String> symbols = exchangeItems.stream()
                            .map(OpenPositionItem::symbol)
                            .map(String::toUpperCase)
                            .distinct()
                            .toList();
                    Map<String, ZerodhaQuoteResponse> quotes = zerodhaQuoteService.quotes(symbols, exchange);
                    for (OpenPositionItem item : exchangeItems) {
                        ZerodhaQuoteResponse quote = quotes.get(item.symbol().toUpperCase());
                        if (quote != null && "success".equalsIgnoreCase(quote.status()) && quote.lastPrice() != null && quote.lastPrice() > 0) {
                            storeMinuteSnapshot(item, quote, now);
                        }
                        updateTodayCandles(item, now);
                    }
                });
    }

    public int reviewDueNow() {
        return reviewItems(jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ? AND next_review_at IS NOT NULL AND next_review_at <= ?
                ORDER BY next_review_at ASC, opened_at ASC
                LIMIT 100
                """, (resultSet, rowNumber) -> map(resultSet), OPEN, OffsetDateTime.now()), false);
    }

    public int reviewAllOpenNow() {
        return reviewItems(jdbcTemplate.query("""
                SELECT * FROM open_positions
                WHERE status = ?
                ORDER BY opened_at ASC
                LIMIT 100
                """, (resultSet, rowNumber) -> map(resultSet), OPEN), true);
    }

    private boolean isPositionSnapshotWindow(OffsetDateTime now) {
        OffsetDateTime indiaNow = now.withOffsetSameInstant(INDIA_ZONE.getRules().getOffset(now.toInstant()));
        DayOfWeek day = indiaNow.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return false;
        }
        LocalTime time = indiaNow.toLocalTime();
        return !time.isBefore(LocalTime.of(9, 0)) && !time.isAfter(LocalTime.of(15, 30));
    }

    private void storeMinuteSnapshot(OpenPositionItem item, ZerodhaQuoteResponse quote, OffsetDateTime now) {
        OffsetDateTime minute = now.truncatedTo(ChronoUnit.MINUTES);
        Integer exists = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM position_minute_snapshots
                WHERE position_id = ? AND snapshot_minute = ?
                """, Integer.class, item.id(), minute);
        if (exists != null && exists > 0) {
            return;
        }
        jdbcTemplate.update("""
                INSERT INTO position_minute_snapshots (
                    position_id, symbol, exchange, side, snapshot_minute, last_price,
                    open_price, high_price, low_price, previous_close, volume,
                    average_price, buy_quantity, sell_quantity, open_interest,
                    quote_timestamp, source_status, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                item.id(),
                item.symbol().toUpperCase(),
                item.exchange(),
                item.side(),
                minute,
                quote.lastPrice(),
                quote.open(),
                quote.high(),
                quote.low(),
                quote.close(),
                quote.volume(),
                quote.averagePrice(),
                quote.buyQuantity(),
                quote.sellQuantity(),
                quote.openInterest(),
                quote.timestamp(),
                quote.sourceStatus(),
                now
        );
        jdbcTemplate.update("""
                UPDATE open_positions
                SET current_price = ?, pnl_percent = ?, source_status = ?, updated_at = ?
                WHERE id = ? AND status = ?
                """,
                quote.lastPrice(),
                round(pnlPercent(item.side(), item.entryPrice(), quote.lastPrice())),
                "live-quote-minute",
                now,
                item.id(),
                OPEN
        );
    }

    public PositionChartResponse chart(long positionId) {
        OpenPositionItem position = find(positionId).orElseThrow(() -> new IllegalArgumentException("Position not found."));
        if (OPEN.equalsIgnoreCase(position.status())) {
            updateTodayCandles(position, OffsetDateTime.now(INDIA_ZONE));
        }
        List<PositionChartCandle> candles = readPositionCandles(position.id(), 500);
        return new PositionChartResponse(
                position.id(),
                position.symbol(),
                position.exchange(),
                position.side(),
                position.entryPrice(),
                position.stopLoss(),
                position.target1(),
                position.target2(),
                position.currentPrice(),
                candles.isEmpty() ? "candle-history-unavailable" : "live-historical-candles",
                OffsetDateTime.now(INDIA_ZONE),
                candles,
                analyzeCandles(position, candles)
        );
    }

    public PositionDailyVolumeProfile dailyVolumeProfile(long positionId) {
        OpenPositionItem position = find(positionId).orElseThrow(() -> new IllegalArgumentException("Position not found."));
        if (position.dailyVolumeProfile() != null && hasDailyVolumeAverages(position.dailyVolumeProfile())) {
            return position.dailyVolumeProfile();
        }
        PositionDailyVolumeProfile profile = dailyVolumeProfile(position);
        jdbcTemplate.update("""
                UPDATE open_positions
                SET daily_volume_profile_json = ?, updated_at = ?
                WHERE id = ?
                """, toJson(profile), OffsetDateTime.now(INDIA_ZONE), position.id());
        return profile;
    }

    private boolean hasDailyVolumeAverages(PositionDailyVolumeProfile profile) {
        return profile.averageVolume5Day() != null
                && profile.averageVolume15Day() != null
                && profile.averageVolume30Day() != null
                && profile.dma5() != null
                && profile.dma10() != null
                && (profile.averageVolume6Month() != null
                        || profile.averageVolume1Year() != null);
    }

    private void backfillTodayCandles(OpenPositionItem item, OffsetDateTime now) {
        OffsetDateTime to = lastCompletedMinuteEnd(now);
        StockCandlesResponse response = zerodhaHistoricalCandleService.todayMinuteCandles(item.symbol(), item.exchange(), to);
        storeCandles(item, response);
    }

    private void updateTodayCandles(OpenPositionItem item, OffsetDateTime now) {
        OffsetDateTime to = lastCompletedMinuteEnd(now);
        OffsetDateTime marketOpen = to.toLocalDate().atTime(9, 15).atZone(INDIA_ZONE).toOffsetDateTime();
        if (to.isBefore(marketOpen)) {
            return;
        }
        OffsetDateTime from = latestStoredCandleTime(item.id())
                .map(time -> time.plusMinutes(1))
                .orElse(marketOpen);
        if (from.isAfter(to)) {
            return;
        }
        StockCandlesResponse response = zerodhaHistoricalCandleService.minuteCandles(item.symbol(), item.exchange(), from, to);
        storeCandles(item, response);
    }

    private OffsetDateTime lastCompletedMinuteEnd(OffsetDateTime now) {
        OffsetDateTime indiaNow = now == null ? OffsetDateTime.now(INDIA_ZONE) : now.withOffsetSameInstant(INDIA_ZONE.getRules().getOffset(now.toInstant()));
        return indiaNow.truncatedTo(ChronoUnit.MINUTES).minusSeconds(1);
    }

    private java.util.Optional<OffsetDateTime> latestStoredCandleTime(long positionId) {
        List<OffsetDateTime> times = jdbcTemplate.query("""
                SELECT candle_time FROM position_intraday_candles
                WHERE position_id = ?
                ORDER BY candle_time DESC
                LIMIT 1
                """, (resultSet, rowNumber) -> resultSet.getObject("candle_time", OffsetDateTime.class), positionId);
        return times.stream().findFirst();
    }

    private void storeCandles(OpenPositionItem item, StockCandlesResponse response) {
        if (response == null || response.candles() == null || response.candles().isEmpty()) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now(INDIA_ZONE);
        for (StockCandle candle : response.candles()) {
            OffsetDateTime candleTime = candle.time().truncatedTo(ChronoUnit.MINUTES);
            Integer exists = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM position_intraday_candles
                    WHERE position_id = ? AND candle_time = ?
                    """, Integer.class, item.id(), candleTime);
            if (exists != null && exists > 0) {
                continue;
            }
            jdbcTemplate.update("""
                    INSERT INTO position_intraday_candles (
                        position_id, symbol, exchange, candle_time, open_price, high_price,
                        low_price, close_price, volume, source_status, created_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    item.id(),
                    item.symbol().toUpperCase(),
                    item.exchange(),
                    candleTime,
                    candle.open(),
                    candle.high(),
                    candle.low(),
                    candle.close(),
                    candle.volume(),
                    response.sourceStatus(),
                    now
            );
        }
    }

    private void captureDailyVolumeProfile(OpenPositionItem item) {
        PositionDailyVolumeProfile profile = dailyVolumeProfile(item);
        jdbcTemplate.update("""
                UPDATE open_positions
                SET daily_volume_profile_json = ?, updated_at = ?
                WHERE id = ?
                """, toJson(profile), OffsetDateTime.now(INDIA_ZONE), item.id());
    }

    private PositionDailyVolumeProfile dailyVolumeProfile(OpenPositionItem item) {
        OffsetDateTime now = OffsetDateTime.now(INDIA_ZONE);
        try {
            ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(item.symbol(), item.exchange());
            Long todayVolume = quote == null ? null : quote.volume();
            StockCandlesResponse daily = zerodhaHistoricalCandleService.dailyPriceCandles(item.symbol(), item.exchange(), 400);
            LocalDate today = now.toLocalDate();
            List<StockCandle> completed = daily.candles().stream()
                    .filter(candle -> candle.time() != null)
                    .filter(candle -> candle.time().atZoneSameInstant(INDIA_ZONE).toLocalDate().isBefore(today))
                    .sorted(Comparator.comparing(StockCandle::time))
                    .toList();
            VolumeAverage fiveDay = averageDailyVolume(completed, 5);
            VolumeAverage fifteenDay = averageDailyVolume(completed, 15);
            VolumeAverage thirtyDay = averageDailyVolume(completed, 30);
            VolumeAverage sixMonth = averageDailyVolume(completed, 126);
            VolumeAverage oneYear = averageDailyVolume(completed, 252);
            Double currentPrice = quote == null ? item.currentPrice() : quote.lastPrice();
            Double dma5 = averageDailyClose(completed, 5);
            Double dma10 = averageDailyClose(completed, 10);
            Double dma20 = averageDailyClose(completed, 20);
            Double dma50 = averageDailyClose(completed, 50);
            Double dma100 = averageDailyClose(completed, 100);
            Double dma200 = averageDailyClose(completed, 200);
            String sourceStatus = "daily-candles:" + daily.sourceStatus()
                    + " / quote:" + (quote == null ? "unavailable" : quote.sourceStatus());
            String warning = completed.isEmpty()
                    ? "No completed daily candles were available for average-volume calculation."
                    : null;
            return new PositionDailyVolumeProfile(
                    todayVolume,
                    fiveDay.average(),
                    fifteenDay.average(),
                    thirtyDay.average(),
                    sixMonth.average(),
                    oneYear.average(),
                    relativeDailyVolume(todayVolume, fiveDay.average()),
                    relativeDailyVolume(todayVolume, fifteenDay.average()),
                    relativeDailyVolume(todayVolume, thirtyDay.average()),
                    relativeDailyVolume(todayVolume, sixMonth.average()),
                    relativeDailyVolume(todayVolume, oneYear.average()),
                    dma5,
                    dma10,
                    dma20,
                    dma50,
                    dma100,
                    dma200,
                    distanceFromAveragePercent(currentPrice, dma5),
                    distanceFromAveragePercent(currentPrice, dma10),
                    distanceFromAveragePercent(currentPrice, dma20),
                    distanceFromAveragePercent(currentPrice, dma50),
                    distanceFromAveragePercent(currentPrice, dma100),
                    distanceFromAveragePercent(currentPrice, dma200),
                    completed.size(),
                    fiveDay.daysUsed(),
                    fifteenDay.daysUsed(),
                    thirtyDay.daysUsed(),
                    sixMonth.daysUsed(),
                    oneYear.daysUsed(),
                    now,
                    sourceStatus,
                    warning
            );
        } catch (RuntimeException exception) {
            return new PositionDailyVolumeProfile(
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
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    now,
                    "unavailable",
                    "Daily volume profile capture failed: " + safeError(exception)
            );
        }
    }

    private VolumeAverage averageDailyVolume(List<StockCandle> completedDailyCandles, int tradingDays) {
        if (completedDailyCandles == null || completedDailyCandles.isEmpty()) {
            return new VolumeAverage(null, 0);
        }
        int fromIndex = Math.max(0, completedDailyCandles.size() - tradingDays);
        List<StockCandle> window = completedDailyCandles.subList(fromIndex, completedDailyCandles.size());
        long average = Math.round(window.stream()
                .mapToLong(StockCandle::volume)
                .average()
                .orElse(0));
        return new VolumeAverage(Math.max(0, average), window.size());
    }

    private Double averageDailyClose(List<StockCandle> completedDailyCandles, int tradingDays) {
        if (completedDailyCandles == null || completedDailyCandles.isEmpty()) {
            return null;
        }
        int fromIndex = Math.max(0, completedDailyCandles.size() - tradingDays);
        List<StockCandle> window = completedDailyCandles.subList(fromIndex, completedDailyCandles.size());
        if (window.isEmpty()) {
            return null;
        }
        return round(window.stream()
                .mapToDouble(StockCandle::close)
                .average()
                .orElse(0));
    }

    private Double relativeDailyVolume(Long todayVolume, Long averageVolume) {
        if (todayVolume == null || averageVolume == null || averageVolume <= 0) {
            return null;
        }
        return round(todayVolume / (double) averageVolume);
    }

    private Double distanceFromAveragePercent(Double currentPrice, Double averagePrice) {
        if (currentPrice == null || averagePrice == null || averagePrice <= 0) {
            return null;
        }
        return round(percent(currentPrice - averagePrice, averagePrice));
    }

    private List<PositionChartCandle> readPositionCandles(long positionId, int limit) {
        return jdbcTemplate.query("""
                SELECT * FROM (
                    SELECT * FROM position_intraday_candles
                    WHERE position_id = ?
                    ORDER BY candle_time DESC
                    LIMIT ?
                )
                ORDER BY candle_time ASC
                """, (resultSet, rowNumber) -> new PositionChartCandle(
                resultSet.getObject("candle_time", OffsetDateTime.class),
                resultSet.getDouble("open_price"),
                resultSet.getDouble("high_price"),
                resultSet.getDouble("low_price"),
                resultSet.getDouble("close_price"),
                resultSet.getLong("volume")
        ), positionId, Math.max(1, limit));
    }

    private PositionChartAnalysis analyzeCandles(OpenPositionItem position, List<PositionChartCandle> chartCandles) {
        if (chartCandles.isEmpty()) {
            return new PositionChartAnalysis(
                    "No candle history",
                    "Candle history is unavailable yet. Complete Zerodha Login or wait for the next market-minute update.",
                    "WAIT",
                    0,
                    0,
                    0,
                    0,
                    50,
                    0,
                    0,
                    new PositionCandlePattern("No pattern", "Neutral", "Low", "Need completed candles before reading candle psychology.", "No candle history."),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of("No completed 1-minute candles are stored for this position yet.")
            );
        }
        List<StockCandle> candles = chartCandles.stream()
                .map(candle -> new StockCandle(candle.time(), candle.open(), candle.high(), candle.low(), candle.close(), candle.volume()))
                .toList();
        double currentPrice = position.currentPrice() == null ? chartCandles.get(chartCandles.size() - 1).close() : position.currentPrice();
        IntradayIndicatorSnapshot indicators = intradayIndicatorCalculator.calculate(candles, currentPrice);
        List<PositionPriceLevel> supports = priceLevels(chartCandles, currentPrice, true);
        List<PositionPriceLevel> resistances = priceLevels(chartCandles, currentPrice, false);
        double firstClose = chartCandles.get(0).close();
        double lastClose = chartCandles.get(chartCandles.size() - 1).close();
        double moveFromOpen = percent(lastClose - firstClose, firstClose);
        double emaSpread = percent(indicators.ema9() - indicators.ema20(), Math.max(1, indicators.ema20()));
        boolean buy = "BUY".equalsIgnoreCase(position.side());
        int rawScore = 50;
        List<String> reasons = new ArrayList<>();
        List<PositionCandlePattern> candlePatterns = candlePatterns(chartCandles, currentPrice, indicators.vwap(), indicators.relativeVolume(), supports, resistances);
        PositionCandlePattern primaryPattern = primaryPattern(candlePatterns);

        if (currentPrice >= indicators.vwap()) {
            rawScore += buy ? 12 : -10;
            reasons.add("Price is above VWAP.");
        } else {
            rawScore += buy ? -12 : 10;
            reasons.add("Price is below VWAP.");
        }
        if (indicators.ema9() >= indicators.ema20()) {
            rawScore += buy ? 10 : -8;
            reasons.add("EMA 9 is above EMA 20.");
        } else {
            rawScore += buy ? -10 : 8;
            reasons.add("EMA 9 is below EMA 20.");
        }
        if (indicators.relativeVolume() >= 1.5) {
            rawScore += 8;
            reasons.add("Relative volume is elevated at " + indicators.relativeVolume() + "x.");
        } else if (indicators.relativeVolume() < 0.75) {
            rawScore -= 5;
            reasons.add("Relative volume is light at " + indicators.relativeVolume() + "x.");
        }
        if (buy && moveFromOpen > 0 || !buy && moveFromOpen < 0) {
            rawScore += 8;
            reasons.add("Intraday move supports the trade side.");
        } else {
            rawScore -= 8;
            reasons.add("Intraday move is against the trade side.");
        }
        if (indicators.rsi() > 72 && buy) {
            rawScore -= 7;
            reasons.add("RSI is hot; pullback risk is higher.");
        } else if (indicators.rsi() < 28 && !buy) {
            rawScore -= 7;
            reasons.add("RSI is stretched down; bounce risk is higher.");
        }
        if ("Bullish".equalsIgnoreCase(primaryPattern.bias())) {
            rawScore += buy ? patternScore(primaryPattern) : -patternScore(primaryPattern);
            reasons.add("Candle pattern: " + primaryPattern.name() + " - " + primaryPattern.expectation());
        } else if ("Bearish".equalsIgnoreCase(primaryPattern.bias())) {
            rawScore += buy ? -patternScore(primaryPattern) : patternScore(primaryPattern);
            reasons.add("Candle pattern: " + primaryPattern.name() + " - " + primaryPattern.expectation());
        } else {
            reasons.add("Candle pattern: " + primaryPattern.name() + " - " + primaryPattern.expectation());
        }

        int confidence = Math.max(5, Math.min(95, rawScore));
        String trend = trendLabel(currentPrice, indicators.vwap(), emaSpread, moveFromOpen);
        String action = confidence >= 70 ? "HOLD_OR_TRAIL"
                : confidence >= 55 ? "WATCH"
                : confidence >= 40 ? "CAUTION"
                : "EXIT_RISK";
        String prediction = predictionText(position, currentPrice, supports, resistances, confidence, trend);
        return new PositionChartAnalysis(
                trend,
                prediction,
                action,
                confidence,
                indicators.vwap(),
                indicators.ema9(),
                indicators.ema20(),
                indicators.rsi(),
                indicators.openingRangeHigh(),
                indicators.openingRangeLow(),
                primaryPattern,
                candlePatterns,
                supports,
                resistances,
                reasons
        );
    }

    private int patternScore(PositionCandlePattern pattern) {
        return switch (pattern.strength()) {
            case "Strong" -> 12;
            case "Moderate" -> 8;
            default -> 4;
        };
    }

    private PositionCandlePattern primaryPattern(List<PositionCandlePattern> patterns) {
        if (patterns == null || patterns.isEmpty()) {
            return new PositionCandlePattern("No clear pattern", "Neutral", "Low", "No strong recent named candle pattern is formed yet.", "Recent candles are mixed.");
        }
        return patterns.get(0);
    }

    private List<PositionCandlePattern> candlePatterns(
            List<PositionChartCandle> candles,
            double currentPrice,
            double vwap,
            double relativeVolume,
            List<PositionPriceLevel> supports,
            List<PositionPriceLevel> resistances
    ) {
        if (candles == null || candles.isEmpty()) {
            return List.of();
        }
        List<PositionChartCandle> recent = candles.subList(Math.max(0, candles.size() - 5), candles.size());
        PositionChartCandle last = recent.get(recent.size() - 1);
        PositionChartCandle previous = recent.size() >= 2 ? recent.get(recent.size() - 2) : null;
        PositionChartCandle thirdLast = recent.size() >= 3 ? recent.get(recent.size() - 3) : null;
        double nearestSupport = supports.isEmpty() ? 0 : supports.get(0).price();
        double nearestResistance = resistances.isEmpty() ? 0 : resistances.get(0).price();
        boolean nearSupport = nearestSupport > 0 && Math.abs(percent(currentPrice - nearestSupport, nearestSupport)) <= 0.45;
        boolean nearResistance = nearestResistance > 0 && Math.abs(percent(nearestResistance - currentPrice, currentPrice)) <= 0.45;
        boolean aboveVwap = vwap > 0 && currentPrice >= vwap;
        boolean belowVwap = vwap > 0 && currentPrice < vwap;
        boolean volumeConfirmed = relativeVolume >= 1.2 || last.volume() >= averageCandleVolume(recent) * 1.25;
        List<PositionCandlePattern> patterns = new ArrayList<>();

        double body = body(last);
        double range = range(last);
        double upperWick = upperWick(last);
        double lowerWick = lowerWick(last);
        boolean green = last.close() >= last.open();
        boolean red = !green;
        boolean smallBody = range > 0 && body / range <= 0.22;
        boolean strongBody = range > 0 && body / range >= 0.70;
        boolean previousSmallBody = previous != null && body(previous) / range(previous) <= 0.30;

        if (previous != null && green && previous.close() < previous.open()
                && last.open() <= previous.close() && last.close() >= previous.open()) {
            patterns.add(pattern("Bullish engulfing", "Bullish", volumeConfirmed ? "Strong" : "Moderate",
                    "Buyers absorbed the prior red candle. Next expectation is upside continuation if price holds the engulfing candle low.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (previous != null && red && previous.close() >= previous.open()
                && last.open() >= previous.close() && last.close() <= previous.open()) {
            patterns.add(pattern("Bearish engulfing", "Bearish", volumeConfirmed ? "Strong" : "Moderate",
                    "Sellers overwhelmed the prior green candle. Next expectation is downside continuation if price stays below the engulfing candle high.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (range > 0 && lowerWick >= body * 2.0 && upperWick <= body * 0.8 && (nearSupport || belowVwap)) {
            patterns.add(pattern("Hammer / pin-bar support rejection", "Bullish", nearSupport && volumeConfirmed ? "Strong" : "Moderate",
                    "Lower wick shows selling was rejected. Next expectation is a bounce if the next candle closes above the hammer high.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (range > 0 && upperWick >= body * 2.0 && lowerWick <= body * 0.8 && (nearResistance || aboveVwap)) {
            patterns.add(pattern("Shooting star / pin-bar resistance rejection", "Bearish", nearResistance && volumeConfirmed ? "Strong" : "Moderate",
                    "Upper wick shows buying was rejected. Next expectation is weakness if the next candle closes below the shooting-star low.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (smallBody) {
            patterns.add(pattern("Doji / indecision candle", "Neutral", nearSupport || nearResistance ? "Moderate" : "Low",
                    "Market is undecided. Next expectation depends on which side of the doji high/low breaks with volume.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (strongBody && green && upperWick <= body * 0.25 && lowerWick <= body * 0.25) {
            patterns.add(pattern("Bullish marubozu", "Bullish", volumeConfirmed ? "Strong" : "Moderate",
                    "Strong green body shows buyers controlled the full candle. Next expectation is continuation while price holds above its midpoint.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (strongBody && red && upperWick <= body * 0.25 && lowerWick <= body * 0.25) {
            patterns.add(pattern("Bearish marubozu", "Bearish", volumeConfirmed ? "Strong" : "Moderate",
                    "Strong red body shows sellers controlled the full candle. Next expectation is continuation while price stays below its midpoint.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (previous != null && last.high() <= previous.high() && last.low() >= previous.low()) {
            patterns.add(pattern("Inside bar compression", "Neutral", "Moderate",
                    "Volatility is compressed. Next expectation is a sharp move after either the inside-bar high or low breaks.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (previous != null && last.high() > previous.high() && last.low() < previous.low()) {
            patterns.add(pattern("Outside bar expansion", green ? "Bullish" : "Bearish", volumeConfirmed ? "Strong" : "Moderate",
                    "Range expanded beyond the prior candle. Next expectation follows the outside bar close direction if its midpoint holds.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (recent.size() >= 3 && recent.subList(recent.size() - 3, recent.size()).stream().allMatch(candle -> candle.close() > candle.open())) {
            patterns.add(pattern("Three white soldiers", "Bullish", volumeConfirmed ? "Strong" : "Moderate",
                    "Three consecutive green candles show persistent buying. Next expectation is continuation, but protect below the last candle low.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (recent.size() >= 3 && recent.subList(recent.size() - 3, recent.size()).stream().allMatch(candle -> candle.close() < candle.open())) {
            patterns.add(pattern("Three black crows", "Bearish", volumeConfirmed ? "Strong" : "Moderate",
                    "Three consecutive red candles show persistent selling. Next expectation is continuation, but protect above the last candle high.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (previous != null && Math.abs(percent(last.high() - previous.high(), Math.max(1, previous.high()))) <= 0.08 && nearResistance) {
            patterns.add(pattern("Tweezer top", "Bearish", "Moderate",
                    "Two candles rejected nearly the same high. Next expectation is downside if price loses the recent low.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (previous != null && Math.abs(percent(last.low() - previous.low(), Math.max(1, previous.low()))) <= 0.08 && nearSupport) {
            patterns.add(pattern("Tweezer bottom", "Bullish", "Moderate",
                    "Two candles rejected nearly the same low. Next expectation is upside if price crosses the recent high.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (thirdLast != null && previous != null && thirdLast.close() < thirdLast.open() && previousSmallBody && green && last.close() > midpoint(thirdLast)) {
            patterns.add(pattern("Morning star", "Bullish", volumeConfirmed ? "Strong" : "Moderate",
                    "Selling slowed and buyers reclaimed the prior body. Next expectation is reversal upward if price holds above the star midpoint.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }
        if (thirdLast != null && previous != null && thirdLast.close() > thirdLast.open() && previousSmallBody && red && last.close() < midpoint(thirdLast)) {
            patterns.add(pattern("Evening star", "Bearish", volumeConfirmed ? "Strong" : "Moderate",
                    "Buying slowed and sellers reclaimed the prior body. Next expectation is reversal downward if price stays below the star midpoint.",
                    contextText(nearSupport, nearResistance, aboveVwap, belowVwap, volumeConfirmed)));
        }

        return patterns.stream()
                .sorted(Comparator.comparingInt(this::patternRank).reversed())
                .limit(5)
                .toList();
    }

    private PositionCandlePattern pattern(String name, String bias, String strength, String expectation, String context) {
        return new PositionCandlePattern(name, bias, strength, expectation, context);
    }

    private int patternRank(PositionCandlePattern pattern) {
        int rank = switch (pattern.strength()) {
            case "Strong" -> 30;
            case "Moderate" -> 20;
            default -> 10;
        };
        if (!"Neutral".equalsIgnoreCase(pattern.bias())) {
            rank += 8;
        }
        if (pattern.context().contains("volume confirmed")) {
            rank += 5;
        }
        if (pattern.context().contains("near support") || pattern.context().contains("near resistance")) {
            rank += 5;
        }
        return rank;
    }

    private String contextText(boolean nearSupport, boolean nearResistance, boolean aboveVwap, boolean belowVwap, boolean volumeConfirmed) {
        List<String> context = new ArrayList<>();
        if (nearSupport) {
            context.add("near support");
        }
        if (nearResistance) {
            context.add("near resistance");
        }
        context.add(aboveVwap ? "above VWAP" : belowVwap ? "below VWAP" : "around VWAP");
        context.add(volumeConfirmed ? "volume confirmed" : "volume not expanded");
        return String.join(", ", context);
    }

    private double body(PositionChartCandle candle) {
        return Math.abs(candle.close() - candle.open());
    }

    private double range(PositionChartCandle candle) {
        return Math.max(0.01, candle.high() - candle.low());
    }

    private double upperWick(PositionChartCandle candle) {
        return candle.high() - Math.max(candle.open(), candle.close());
    }

    private double lowerWick(PositionChartCandle candle) {
        return Math.min(candle.open(), candle.close()) - candle.low();
    }

    private double midpoint(PositionChartCandle candle) {
        return (candle.open() + candle.close()) / 2;
    }

    private String trendLabel(double currentPrice, double vwap, double emaSpread, double moveFromOpen) {
        if (currentPrice >= vwap && emaSpread > 0.05 && moveFromOpen > 0) {
            return "Bullish continuation";
        }
        if (currentPrice <= vwap && emaSpread < -0.05 && moveFromOpen < 0) {
            return "Bearish continuation";
        }
        if (Math.abs(emaSpread) <= 0.05) {
            return "Sideways";
        }
        return "Mixed";
    }

    private String predictionText(OpenPositionItem position, double currentPrice, List<PositionPriceLevel> supports, List<PositionPriceLevel> resistances, int confidence, String trend) {
        String nearestSupport = supports.isEmpty() ? "unknown support" : "support near Rs " + round(supports.get(0).price());
        String nearestResistance = resistances.isEmpty() ? "unknown resistance" : "resistance near Rs " + round(resistances.get(0).price());
        if ("BUY".equalsIgnoreCase(position.side())) {
            if (confidence >= 70) {
                return "BUY position remains healthy. A break above " + nearestResistance + " with volume can extend the move; trail risk above " + nearestSupport + ".";
            }
            if (confidence < 40) {
                return "BUY position is weakening. If price loses " + nearestSupport + ", exit risk increases; upside needs reclaim toward " + nearestResistance + ".";
            }
            return "BUY position is " + trend.toLowerCase() + ". Watch " + nearestResistance + " for breakout and " + nearestSupport + " for failure.";
        }
        if (confidence >= 70) {
            return "SELL position remains healthy. A break below " + nearestSupport + " can extend downside; watch rejection near " + nearestResistance + ".";
        }
        if (confidence < 40) {
            return "SELL position is weakening. Reclaim above " + nearestResistance + " raises cover risk; downside needs break below " + nearestSupport + ".";
        }
        return "SELL position is " + trend.toLowerCase() + ". Watch " + nearestSupport + " for breakdown and " + nearestResistance + " for failure.";
    }

    private List<PositionPriceLevel> priceLevels(List<PositionChartCandle> candles, double currentPrice, boolean support) {
        List<Double> candidates = new ArrayList<>();
        for (int index = 1; index < candles.size() - 1; index++) {
            PositionChartCandle previous = candles.get(index - 1);
            PositionChartCandle candle = candles.get(index);
            PositionChartCandle next = candles.get(index + 1);
            if (support && candle.low() <= previous.low() && candle.low() <= next.low() && candle.low() <= currentPrice) {
                candidates.add(candle.low());
            }
            if (!support && candle.high() >= previous.high() && candle.high() >= next.high() && candle.high() >= currentPrice) {
                candidates.add(candle.high());
            }
        }
        double dayLow = candles.stream().mapToDouble(PositionChartCandle::low).min().orElse(currentPrice);
        double dayHigh = candles.stream().mapToDouble(PositionChartCandle::high).max().orElse(currentPrice);
        if (support && dayLow <= currentPrice) {
            candidates.add(dayLow);
        }
        if (!support && dayHigh >= currentPrice) {
            candidates.add(dayHigh);
        }
        List<PositionPriceLevel> grouped = groupedLevels(candidates, currentPrice, support);
        Comparator<PositionPriceLevel> comparator = support
                ? Comparator.comparingDouble(PositionPriceLevel::price).reversed()
                : Comparator.comparingDouble(PositionPriceLevel::price);
        return grouped.stream()
                .sorted(comparator)
                .limit(4)
                .toList();
    }

    private List<PositionPriceLevel> groupedLevels(List<Double> rawLevels, double currentPrice, boolean support) {
        List<PositionPriceLevel> levels = new ArrayList<>();
        double tolerance = Math.max(0.5, currentPrice * 0.0015);
        for (double rawLevel : rawLevels.stream().sorted().toList()) {
            PositionPriceLevel match = null;
            for (PositionPriceLevel level : levels) {
                if (Math.abs(level.price() - rawLevel) <= tolerance) {
                    match = level;
                    break;
                }
            }
            if (match == null) {
                levels.add(new PositionPriceLevel(support ? "Support" : "Resistance", round(rawLevel), 1));
            } else {
                levels.remove(match);
                double mergedPrice = ((match.price() * match.touches()) + rawLevel) / (match.touches() + 1);
                levels.add(new PositionPriceLevel(match.label(), round(mergedPrice), match.touches() + 1));
            }
        }
        return levels.stream()
                .sorted(Comparator.comparingInt(PositionPriceLevel::touches).reversed())
                .limit(8)
                .toList();
    }

    private List<PositionMinuteSnapshot> recentMinuteSnapshots(long positionId, int limit) {
        List<PositionMinuteSnapshot> rows = jdbcTemplate.query("""
                SELECT * FROM position_minute_snapshots
                WHERE position_id = ?
                ORDER BY snapshot_minute DESC
                LIMIT ?
                """, (resultSet, rowNumber) -> new PositionMinuteSnapshot(
                resultSet.getObject("snapshot_minute", OffsetDateTime.class),
                resultSet.getDouble("last_price"),
                nullableDouble(resultSet, "open_price"),
                nullableDouble(resultSet, "high_price"),
                nullableDouble(resultSet, "low_price"),
                nullableDouble(resultSet, "previous_close"),
                nullableLong(resultSet, "volume"),
                nullableDouble(resultSet, "average_price"),
                nullableLong(resultSet, "buy_quantity"),
                nullableLong(resultSet, "sell_quantity"),
                nullableLong(resultSet, "open_interest"),
                resultSet.getObject("quote_timestamp", OffsetDateTime.class)
        ), positionId, Math.max(1, limit));
        Collections.reverse(rows);
        return rows;
    }

    private PositionTimelineMetrics timelineMetrics(OpenPositionItem position) {
        List<PositionMinuteSnapshot> snapshots = recentMinuteSnapshots(position.id(), 60);
        if (snapshots.isEmpty()) {
            return PositionTimelineMetrics.empty();
        }
        PositionMinuteSnapshot latest = snapshots.get(snapshots.size() - 1);
        PositionMinuteSnapshot previous = snapshots.size() >= 2 ? snapshots.get(snapshots.size() - 2) : null;
        PositionMinuteSnapshot fiveMinuteReference = snapshots.get(Math.max(0, snapshots.size() - 6));
        Double oneMinuteChange = previous == null ? null : percent(latest.lastPrice() - previous.lastPrice(), previous.lastPrice());
        Double fiveMinuteChange = snapshots.size() < 2 ? null : percent(latest.lastPrice() - fiveMinuteReference.lastPrice(), fiveMinuteReference.lastPrice());
        double highSinceOpen = snapshots.stream().mapToDouble(PositionMinuteSnapshot::lastPrice).max().orElse(latest.lastPrice());
        Double drawdownFromHigh = highSinceOpen <= 0 ? null : percent(latest.lastPrice() - highSinceOpen, highSinceOpen);

        int rising = 0;
        int falling = 0;
        int start = Math.max(1, snapshots.size() - 6);
        for (int index = start; index < snapshots.size(); index++) {
            double change = snapshots.get(index).lastPrice() - snapshots.get(index - 1).lastPrice();
            if (change > 0) {
                rising++;
            } else if (change < 0) {
                falling++;
            }
        }

        String volumeTrend = minuteVolumeTrend(snapshots);
        String momentumState = minuteMomentumState(position.side(), oneMinuteChange, fiveMinuteChange, rising, falling, drawdownFromHigh);
        String signal = minuteHistorySignal(momentumState);
        String summary = "Minute history: " + snapshots.size() + " snapshots, 1m "
                + formatMetric(oneMinuteChange) + ", 5m " + formatMetric(fiveMinuteChange)
                + ", drawdown from tracked high " + formatMetric(drawdownFromHigh)
                + ", last candles rising/falling " + rising + "/" + falling
                + ", volume " + volumeTrend + ".";
        return new PositionTimelineMetrics(
                snapshots.size(),
                latest.snapshotMinute(),
                oneMinuteChange,
                fiveMinuteChange,
                highSinceOpen,
                drawdownFromHigh,
                rising,
                falling,
                volumeTrend,
                momentumState,
                signal,
                summary
        );
    }

    private String minuteVolumeTrend(List<PositionMinuteSnapshot> snapshots) {
        if (snapshots.size() < 3) {
            return "warming-up";
        }
        PositionMinuteSnapshot latest = snapshots.get(snapshots.size() - 1);
        PositionMinuteSnapshot previous = snapshots.get(snapshots.size() - 2);
        PositionMinuteSnapshot beforePrevious = snapshots.get(snapshots.size() - 3);
        if (latest.volume() == null || previous.volume() == null || beforePrevious.volume() == null) {
            return "unknown";
        }
        long latestDelta = Math.max(0, latest.volume() - previous.volume());
        long previousDelta = Math.max(0, previous.volume() - beforePrevious.volume());
        if (latestDelta <= 0 && previousDelta <= 0) {
            return "flat";
        }
        if (previousDelta <= 0 || latestDelta >= previousDelta * 1.5) {
            return "expanding";
        }
        if (latestDelta <= previousDelta * 0.7) {
            return "fading";
        }
        return "steady";
    }

    private String minuteMomentumState(String side, Double oneMinuteChange, Double fiveMinuteChange, int rising, int falling, Double drawdownFromHigh) {
        boolean buy = !"SELL".equalsIgnoreCase(side);
        double one = oneMinuteChange == null ? 0 : oneMinuteChange;
        double five = fiveMinuteChange == null ? 0 : fiveMinuteChange;
        double drawdown = drawdownFromHigh == null ? 0 : Math.abs(Math.min(0, drawdownFromHigh));
        boolean favorableFive = buy ? five > 0.20 : five < -0.20;
        boolean unfavorableFive = buy ? five < -0.20 : five > 0.20;
        boolean favorableOne = buy ? one >= 0 : one <= 0;
        int favorableCandles = buy ? rising : falling;
        int unfavorableCandles = buy ? falling : rising;
        if (favorableFive && favorableOne && favorableCandles >= 3) {
            return "continuing";
        }
        if (unfavorableFive || unfavorableCandles >= 4 || drawdown >= 0.75) {
            return "weakening";
        }
        if (Math.abs(five) < 0.10 && Math.abs(one) < 0.05) {
            return "sideways";
        }
        return "mixed";
    }

    private String minuteHistorySignal(String momentumState) {
        return switch (momentumState) {
            case "continuing" -> "History confirms trade direction";
            case "weakening" -> "History warns momentum is fading";
            case "sideways" -> "History shows range-bound movement";
            default -> "History is mixed";
        };
    }

    private String formatMetric(Double value) {
        return value == null ? "n/a" : round(value) + "%";
    }

    public java.util.Optional<OpenPositionItem> find(long positionId) {
        return jdbcTemplate.query("SELECT * FROM open_positions WHERE id = ?",
                (resultSet, rowNumber) -> map(resultSet), positionId).stream().findFirst();
    }

    private java.util.Optional<OpenPositionItem> findBySymbol(String symbol) {
        return jdbcTemplate.query("""
                        SELECT * FROM open_positions
                        WHERE UPPER(symbol) = ?
                        ORDER BY opened_at DESC
                        LIMIT 1
                        """,
                (resultSet, rowNumber) -> map(resultSet), symbol.toUpperCase()).stream().findFirst();
    }

    private int reviewItems(List<OpenPositionItem> items, boolean forceRefresh) {
        if (items == null || items.isEmpty()) {
            return 0;
        }

        List<Stock> stocks = items.stream()
                .map(item -> new Stock(item.symbol(), item.companyName(), item.sector(), item.exchange()))
                .toList();
        marketDataProvider.prepareIntradayScan(stocks);
        try {
            MarketContext sharedMarketContext = safeMarketContext();
            return reviewItemsInParallel(items, forceRefresh, sharedMarketContext);
        } finally {
            marketDataProvider.finishIntradayScan();
        }
    }

    private boolean review(long positionId, boolean forceRefresh) {
        OpenPositionItem position = find(positionId).orElse(null);
        if (position == null || !OPEN.equalsIgnoreCase(position.status())) {
            return false;
        }
        marketDataProvider.prepareIntradayScan(List.of(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange())));
        try {
            return review(position, forceRefresh, safeMarketContext());
        } finally {
            marketDataProvider.finishIntradayScan();
        }
    }

    private int reviewItemsInParallel(List<OpenPositionItem> items, boolean forceRefresh, MarketContext marketContext) {
        int workers = Math.max(1, Math.min(Math.min(reviewParallelism, 8), items.size()));
        ExecutorService executor = Executors.newFixedThreadPool(workers, positionReviewThreadFactory());
        CompletionService<Boolean> completionService = new ExecutorCompletionService<>(executor);
        int submitted = 0;
        for (OpenPositionItem item : items) {
            completionService.submit(reviewTask(item, forceRefresh, marketContext));
            submitted++;
        }

        int updated = 0;
        try {
            for (int index = 0; index < submitted; index++) {
                Future<Boolean> future = completionService.take();
                if (Boolean.TRUE.equals(future.get())) {
                    updated++;
                }
            }
            return updated;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Position review was interrupted.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Position review failed: " + safeError(exception), exception);
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Boolean> reviewTask(OpenPositionItem item, boolean forceRefresh, MarketContext marketContext) {
        return () -> review(item, forceRefresh, marketContext);
    }

    private ThreadFactory positionReviewThreadFactory() {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, "position-review-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    private boolean review(OpenPositionItem position, boolean forceRefresh, MarketContext marketContext) {
        if (position == null || !OPEN.equalsIgnoreCase(position.status())) {
            return false;
        }

        OffsetDateTime now = OffsetDateTime.now();
        try {
            IntradaySnapshot snapshot = forceRefresh
                    ? delegatingMarketDataProvider.intradaySnapshot(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange()), true)
                    : marketDataProvider.intradaySnapshot(new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange()));
            Stock stock = new Stock(position.symbol(), position.companyName(), position.sector(), position.exchange());
            Candidate candidate = new Candidate(stock, CandidateSource.SCAN_UNIVERSE, "Tracked open position");

            int technicalScoreValue = TechnicalSignalCalculator.evaluate(position.side(), snapshot).score();
            double priceMovePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
            double intradayRangePercent = percent(snapshot.high() - snapshot.low(), snapshot.currentPrice());
            int volumeScoreValue = VolumeSignalCalculator.combinedScore(snapshot, priceMovePercent, intradayRangePercent);
            int riskScoreValue = riskScore(position, snapshot);
            BullishProbabilityCalculator.Result bullishResult = BullishProbabilityCalculator.evaluate(
                    snapshot, loadPreviousSnapshot(position.id()));
            ZerodhaQuoteResponse quote = zerodhaQuoteService.quote(position.symbol(), position.exchange());
            PositionIntradayHealth health = intradayHealth(position, snapshot, quote, position.intradayHealth(), position.exchange(), now);

            AgentSummary market = marketContextAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);
            AgentSummary volumeLiquidity = volumeLiquidityAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);
            AgentSummary technical = technicalAnalysisAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);
            AgentSummary risk = riskManagementAgent.analyze(candidate, reviewContext(marketContext, snapshot, position, technicalScoreValue, volumeScoreValue, riskScoreValue), now);

            List<AgentSummary> summaries = List.of(market, volumeLiquidity, technical, risk);
            PositionAdvice advice = advice(position, snapshot, marketContext, technical, volumeLiquidity, risk);
            advice = adjustAdviceForMinuteHistory(advice, health);
            PositionRiskPlan riskPlan = dynamicRiskPlan(position, snapshot, health, readPositionCandles(position.id(), 500));
            List<String> evidence = new ArrayList<>(advice.evidence());
            evidence.addAll(riskPlan.evidence());
            evidence.addAll(healthEvidence(health));
            evidence.addAll(zerodhaQuoteRawEvidence(quote));
            evidence.add("Review mode: batch-prepared quotes, shared market context, candle-based stock review.");
            evidence.add("Position review workers: " + Math.max(1, Math.min(Math.min(reviewParallelism, 8), 100)));
            List<String> warnings = new ArrayList<>(advice.warnings());
            warnings.addAll(riskPlan.warnings());
            warnings.addAll(health.warnings());
            PositionAdvice plannedAdvice = applyRiskPlanToAdvice(advice, riskPlan);
            jdbcTemplate.update("""
                    UPDATE open_positions
                    SET current_price = ?, pnl_percent = ?, target1 = ?, target2 = ?, stop_loss = ?,
                        suggestion_action = ?, suggestion_strength = ?,
                        suggestion_summary = ?, review_evidence_json = ?, review_warnings_json = ?,
                        source_status = ?, review_count = review_count + 1,
                        last_reviewed_at = ?, next_review_at = ?, updated_at = ?, last_error = NULL,
                        bullish_probability_json = ?, prev_snapshot_json = ?, intraday_health_json = ?
                    WHERE id = ?
                    """,
                    snapshot.currentPrice(),
                    plannedAdvice.pnlPercent(),
                    riskPlan.target1(),
                    riskPlan.target2(),
                    riskPlan.stopLoss(),
                    plannedAdvice.suggestionAction(),
                    plannedAdvice.suggestionStrength(),
                    plannedAdvice.summary(),
                    toJson(evidence),
                    toJson(warnings),
                    snapshotSourceStatus(),
                    now,
                    nextReviewAt(now),
                    now,
                    toJson(bullishResult),
                    toJson(BullishProbabilityCalculator.toPreviousSnapshot(snapshot, bullishResult.totalScore(), now)),
                    toJson(health),
                    position.id()
            );
            return true;
        } catch (Exception exception) {
            jdbcTemplate.update("""
                    UPDATE open_positions
                    SET last_error = ?, last_reviewed_at = ?, next_review_at = ?, updated_at = ?
                    WHERE id = ?
                    """,
                    safeError(exception),
                    now,
                    nextReviewAt(now),
                    now,
                    position.id()
            );
            return false;
        }
    }

    private PositionAdvice advice(
            OpenPositionItem position,
            IntradaySnapshot snapshot,
            MarketContext marketContext,
            AgentSummary technical,
            AgentSummary volumeLiquidity,
            AgentSummary risk
    ) {
        double pnlPercent = pnlPercent(position.side(), position.entryPrice(), snapshot.currentPrice());
        double distanceToTarget1 = position.side().equalsIgnoreCase("BUY")
                ? percent(snapshot.currentPrice() - position.target1(), position.entryPrice())
                : percent(position.target1() - snapshot.currentPrice(), position.entryPrice());
        double distanceToStop = position.side().equalsIgnoreCase("BUY")
                ? percent(snapshot.currentPrice() - position.stopLoss(), position.entryPrice())
                : percent(position.stopLoss() - snapshot.currentPrice(), position.entryPrice());
        String marketBias = marketContext.marketBias();
        String technicalSignal = technical.signal().toLowerCase();
        String volumeLiquiditySignal = volumeLiquidity.signal().toLowerCase();
        List<String> warnings = new ArrayList<>(List.of(
                "Review is based on live price, VWAP, EMA, RSI, and market context."
        ));
        warnings.addAll(technical.warnings());
        warnings.addAll(volumeLiquidity.warnings());
        warnings.addAll(risk.warnings());

        String suggestionAction;
        String suggestionStrength;
        String summary;

        if (position.side().equalsIgnoreCase("BUY")) {
            if (snapshot.currentPrice() <= position.stopLoss() || pnlPercent <= -1.5) {
                suggestionAction = CUT_LOSS;
                suggestionStrength = "Strong";
                summary = "BUY position is slipping below risk tolerance. Exit now before the stop-loss is hit.";
            } else if (snapshot.currentPrice() >= position.target2() || pnlPercent >= 3.0) {
                suggestionAction = BOOK_PROFIT;
                suggestionStrength = "Strong";
                summary = "BUY position has reached strong profit territory. Book profit or trail aggressively.";
            } else if (snapshot.currentPrice() >= position.target1()
                    && technicalSignal.contains("strong buy")
                    && !marketBias.equalsIgnoreCase("Bearish")) {
                suggestionAction = TRAIL_STOP;
                suggestionStrength = "Moderate";
                summary = "BUY position is working. Trail the stop and let the trend continue if momentum holds.";
            } else if (technicalSignal.contains("overextended") || marketBias.equalsIgnoreCase("Bearish")) {
                suggestionAction = EXIT;
                suggestionStrength = "Moderate";
                summary = "BUY position is showing caution flags. Reduce exposure or exit on strength.";
            } else {
                suggestionAction = HOLD;
                suggestionStrength = "Moderate";
                summary = "BUY position is still valid. Hold while price stays above key support and VWAP.";
            }
        } else {
            if (snapshot.currentPrice() >= position.stopLoss() || pnlPercent <= -1.5) {
                suggestionAction = CUT_LOSS;
                suggestionStrength = "Strong";
                summary = "SELL position is moving against the short. Cover now before the stop-loss is hit.";
            } else if (snapshot.currentPrice() <= position.target2() || pnlPercent >= 3.0) {
                suggestionAction = BOOK_PROFIT;
                suggestionStrength = "Strong";
                summary = "SELL position has reached strong profit territory. Cover or trail the stop.";
            } else if (snapshot.currentPrice() <= position.target1()
                    && technicalSignal.contains("strong sell")
                    && !marketBias.equalsIgnoreCase("Bullish")) {
                suggestionAction = TRAIL_STOP;
                suggestionStrength = "Moderate";
                summary = "SELL position is working. Trail the stop and keep the short only while momentum stays weak.";
            } else if (technicalSignal.contains("overextended") || marketBias.equalsIgnoreCase("Bullish")) {
                suggestionAction = EXIT;
                suggestionStrength = "Moderate";
                summary = "SELL position is showing caution flags. Reduce exposure or exit on weakness.";
            } else {
                suggestionAction = HOLD;
                suggestionStrength = "Moderate";
                summary = "SELL position is still valid. Hold while price stays below key resistance and VWAP.";
            }
        }

        if (volumeLiquiditySignal.contains("reject") || volumeLiquiditySignal.contains("weak")) {
            suggestionStrength = "Caution";
            summary = summary + " Liquidity is weak, so keep size small.";
        }
        if (volumeLiquiditySignal.contains("normal volume")) {
            suggestionStrength = "Caution";
            summary = summary + " Volume confirmation is still normal, not explosive.";
        }
        if (Math.abs(distanceToTarget1) < 0.35) {
            summary = summary + " The first target is close enough to manage actively.";
        }
        if (Math.abs(distanceToStop) < 0.35) {
            summary = summary + " The stop-loss is close, so discipline matters.";
        }

        return new PositionAdvice(
                round(pnlPercent),
                suggestionAction,
                suggestionStrength,
                summary,
                warnings,
                List.of(
                        "Current price: Rs " + round(snapshot.currentPrice()),
                        "Entry price: Rs " + round(position.entryPrice()),
                        "P/L: " + round(pnlPercent) + "%",
                        "VWAP: Rs " + round(snapshot.vwap()),
                        "EMA9: Rs " + round(snapshot.ema9()),
                        "EMA20: Rs " + round(snapshot.ema20()),
                        "RSI: " + round(snapshot.rsi()),
                        "Relative volume: " + round(snapshot.relativeVolume()) + "x",
                        "Market bias: " + marketBias,
                        "Technical signal: " + technical.signal(),
                        "Volume & liquidity signal: " + volumeLiquidity.signal(),
                        "Risk signal: " + risk.signal()
                )
        );
    }

    private PositionAdvice applyRiskPlanToAdvice(PositionAdvice advice, PositionRiskPlan riskPlan) {
        if (!riskPlan.exitNow()) {
            return new PositionAdvice(
                    advice.pnlPercent(),
                    advice.suggestionAction(),
                    advice.suggestionStrength(),
                    advice.summary() + " " + riskPlan.note(),
                    advice.warnings(),
                    advice.evidence()
            );
        }
        String action = CUT_LOSS.equalsIgnoreCase(advice.suggestionAction()) ? CUT_LOSS : EXIT;
        return new PositionAdvice(
                advice.pnlPercent(),
                action,
                "Strong",
                "URGENT EXIT: " + riskPlan.note(),
                advice.warnings(),
                advice.evidence()
        );
    }

    private PositionAdvice adjustAdviceForMinuteHistory(PositionAdvice advice, PositionIntradayHealth health) {
        if (health == null || health.minuteSnapshotCount() < 4) {
            return advice;
        }
        if (!"weakening".equalsIgnoreCase(health.minuteMomentumState())) {
            return advice;
        }
        List<String> warnings = new ArrayList<>(advice.warnings());
        warnings.add("Minute-by-minute history is weakening: " + health.minuteHistorySummary());
        String action = advice.suggestionAction();
        String strength = advice.suggestionStrength();
        String summary = advice.summary() + " Minute history is fading, so tighten the stop and avoid adding size.";
        if (HOLD.equalsIgnoreCase(action)) {
            action = TRAIL_STOP;
            strength = "Caution";
            summary = "Position is still open, but minute history is weakening. Trail the stop or book partial profit instead of passively holding.";
        }
        return new PositionAdvice(
                advice.pnlPercent(),
                action,
                strength,
                summary,
                warnings,
                advice.evidence()
        );
    }

    private PositionRiskPlan dynamicRiskPlan(
            OpenPositionItem position,
            IntradaySnapshot snapshot,
            PositionIntradayHealth health,
            List<PositionChartCandle> rawCandles
    ) {
        boolean buy = !"SELL".equalsIgnoreCase(position.side());
        double currentPrice = snapshot.currentPrice();
        List<PositionChartCandle> candles = rawCandles == null
                ? List.of()
                : rawCandles.stream()
                        .sorted(Comparator.comparing(PositionChartCandle::time))
                        .toList();
        List<PositionChartCandle> recent = candles.subList(Math.max(0, candles.size() - 12), candles.size());
        List<PositionPriceLevel> supports = candles.size() < 3 ? List.of() : priceLevels(candles, currentPrice, true);
        List<PositionPriceLevel> resistances = candles.size() < 3 ? List.of() : priceLevels(candles, currentPrice, false);
        PositionCandlePattern primaryPattern = primaryPattern(candlePatterns(candles, currentPrice, snapshot.vwap(), snapshot.relativeVolume(), supports, resistances));
        double nearestSupport = supports.isEmpty() ? 0 : supports.get(0).price();
        double nearestResistance = resistances.isEmpty() ? 0 : resistances.get(0).price();
        double recentLow = recent.stream().mapToDouble(PositionChartCandle::low).min().orElse(snapshot.low());
        double recentHigh = recent.stream().mapToDouble(PositionChartCandle::high).max().orElse(snapshot.high());
        List<PositionChartCandle> openingRange = candles.subList(0, Math.min(15, candles.size()));
        double openingHigh = openingRange.stream().mapToDouble(PositionChartCandle::high).max().orElse(snapshot.open());
        double openingLow = openingRange.stream().mapToDouble(PositionChartCandle::low).min().orElse(snapshot.open());
        double vwap = snapshot.vwap() > 0 ? snapshot.vwap() : currentPrice;
        double ema20 = snapshot.ema20() > 0 ? snapshot.ema20() : currentPrice;
        double atrDistance = health == null || health.atrStopDistance() == null || health.atrStopDistance() <= 0
                ? 0
                : health.atrStopDistance();
        double dayRisk = Math.abs(snapshot.high() - snapshot.low()) * 0.18;
        double entryRisk = Math.abs(currentPrice - position.entryPrice()) * 0.45;
        double minimumRisk = Math.max(0.05, currentPrice * 0.004);
        double riskDistance = Math.max(minimumRisk, Math.max(atrDistance, Math.max(dayRisk, entryRisk)));
        double previousStop = position.stopLoss() > 0 ? position.stopLoss() : buy ? currentPrice - riskDistance : currentPrice + riskDistance;
        double dynamicStop;
        double target1;
        double target2;
        double target3;
        List<String> evidence = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        double lastVolume = recent.isEmpty() ? snapshot.volume() : recent.get(recent.size() - 1).volume();
        double averageRecentVolume = averageCandleVolume(recent);
        boolean volumeExpansion = snapshot.relativeVolume() >= 1.5
                || (averageRecentVolume > 0 && lastVolume >= averageRecentVolume * 1.35);
        int greenCandles = countRecentCandles(recent, true);
        int redCandles = countRecentCandles(recent, false);
        int closesAboveVwap = countClosesAround(recent, vwap, true);
        int closesBelowVwap = countClosesAround(recent, vwap, false);
        boolean brokeOpeningHigh = currentPrice > openingHigh && volumeExpansion;
        boolean brokeOpeningLow = currentPrice < openingLow && volumeExpansion;
        boolean nearVwap = Math.abs(percent(currentPrice - vwap, vwap)) <= 0.18;
        boolean stuck = nearVwap
                && Math.abs(percent(recentHigh - recentLow, Math.max(1, currentPrice))) <= 0.75
                && !volumeExpansion;

        if (buy) {
            double supportAnchor = highestBelow(currentPrice, nearestSupport, recentLow, openingLow, snapshot.low(), vwap, ema20);
            dynamicStop = supportAnchor > 0 ? supportAnchor - riskDistance * 0.15 : currentPrice - riskDistance;
            if (currentPrice > position.entryPrice()) {
                dynamicStop = Math.max(dynamicStop, Math.min(position.entryPrice(), currentPrice - riskDistance * 0.35));
            }
            dynamicStop = Math.max(previousStop, dynamicStop);
            dynamicStop = Math.min(dynamicStop, currentPrice - minimumRisk * 0.35);
            target1 = nearestResistance > currentPrice ? nearestResistance : Math.max(recentHigh, currentPrice + riskDistance * 1.35);
            target2 = Math.max(target1 + minimumRisk, currentPrice + Math.abs(currentPrice - dynamicStop) * 2.2);
            target3 = Math.max(target2 + minimumRisk, currentPrice + Math.abs(currentPrice - dynamicStop) * 3.2);
        } else {
            double resistanceAnchor = lowestAbove(currentPrice, nearestResistance, recentHigh, openingHigh, snapshot.high(), vwap, ema20);
            dynamicStop = resistanceAnchor > 0 ? resistanceAnchor + riskDistance * 0.15 : currentPrice + riskDistance;
            if (currentPrice < position.entryPrice()) {
                dynamicStop = Math.min(dynamicStop, Math.max(position.entryPrice(), currentPrice + riskDistance * 0.35));
            }
            dynamicStop = Math.min(previousStop, dynamicStop);
            dynamicStop = Math.max(dynamicStop, currentPrice + minimumRisk * 0.35);
            target1 = nearestSupport > 0 && nearestSupport < currentPrice ? nearestSupport : Math.min(recentLow, currentPrice - riskDistance * 1.35);
            target2 = Math.min(target1 - minimumRisk, currentPrice - Math.abs(dynamicStop - currentPrice) * 2.2);
            target3 = Math.min(target2 - minimumRisk, currentPrice - Math.abs(dynamicStop - currentPrice) * 3.2);
        }

        boolean exitNow = buy
                ? currentPrice <= dynamicStop
                        || (closesBelowVwap >= 4 && currentPrice < vwap && redCandles >= 3)
                        || (nearestSupport > 0 && currentPrice < nearestSupport && volumeExpansion)
                        || (brokeOpeningLow && redCandles >= 3)
                        || ("Bearish".equalsIgnoreCase(primaryPattern.bias()) && "Strong".equalsIgnoreCase(primaryPattern.strength()) && currentPrice < lastPatternRiskLevel(recent, true))
                : currentPrice >= dynamicStop
                        || (closesAboveVwap >= 4 && currentPrice > vwap && greenCandles >= 3)
                        || (nearestResistance > 0 && currentPrice > nearestResistance && volumeExpansion)
                        || (brokeOpeningHigh && greenCandles >= 3)
                        || ("Bullish".equalsIgnoreCase(primaryPattern.bias()) && "Strong".equalsIgnoreCase(primaryPattern.strength()) && currentPrice > lastPatternRiskLevel(recent, false));

        String state;
        String note;
        if (exitNow) {
            state = buy ? "Breakdown risk" : "Breakout risk";
            note = buy
                    ? "BUY broke intraday risk structure. Price is below protection near Rs " + round(dynamicStop) + "; exit immediately or reduce before damage grows."
                    : "SELL broke intraday risk structure. Price is above protection near Rs " + round(dynamicStop) + "; cover immediately or reduce before damage grows.";
            warnings.add("URGENT EXIT: " + note);
        } else if (buy && brokeOpeningHigh || !buy && brokeOpeningLow) {
            state = buy ? "Breakout continuation" : "Breakdown continuation";
            note = buy
                    ? "Price is breaking above the opening range with volume. Trade is healthy; trail stop near Rs " + round(dynamicStop) + "."
                    : "Price is breaking below the opening range with volume. Trade is healthy; trail stop near Rs " + round(dynamicStop) + ".";
        } else if (stuck) {
            state = "Range bound";
            note = "Price is stuck near VWAP between Rs " + round(recentLow) + " and Rs " + round(recentHigh)
                    + ". Do not add size; wait for range break and protect Rs " + round(dynamicStop) + ".";
            warnings.add("Position is range-bound; avoid averaging until price leaves the current band.");
        } else if (buy && closesAboveVwap >= 4 || !buy && closesBelowVwap >= 4) {
            state = "Safe trend";
            note = "Do not worry yet: recent 1-minute candles are respecting VWAP and the dynamic stop is Rs " + round(dynamicStop) + ".";
        } else {
            state = "Mixed watch";
            note = "Momentum is mixed. Keep position only while price respects Rs " + round(dynamicStop)
                    + " and watch next decision level near Rs " + round(buy ? target1 : target1) + ".";
            warnings.add("Momentum is mixed; use the updated stop strictly.");
        }

        evidence.add("Dynamic risk state: " + state);
        evidence.add("Algo note: " + note);
        evidence.add("Candle pattern intelligence: " + primaryPattern.name() + " (" + primaryPattern.bias() + ", " + primaryPattern.strength() + ") - " + primaryPattern.expectation());
        evidence.add("Candle pattern context: " + primaryPattern.context());
        evidence.add("Updated entry anchor: Rs " + round(position.entryPrice()));
        evidence.add("Updated stop-loss: Rs " + round(dynamicStop));
        evidence.add("Updated targets: T1 Rs " + round(target1) + ", T2 Rs " + round(target2) + ", T3 Rs " + round(target3));
        evidence.add("Support/resistance: nearest support Rs " + (nearestSupport > 0 ? round(nearestSupport) : "-")
                + ", nearest resistance Rs " + (nearestResistance > 0 ? round(nearestResistance) : "-"));
        evidence.add("Opening range: high Rs " + round(openingHigh) + ", low Rs " + round(openingLow));
        evidence.add("Recent candle pressure: green/red " + greenCandles + "/" + redCandles
                + ", closes above/below VWAP " + closesAboveVwap + "/" + closesBelowVwap);
        evidence.add("Volume confirmation: " + (volumeExpansion ? "expanding" : "not expanding")
                + " (relative volume " + round(snapshot.relativeVolume()) + "x)");

        return new PositionRiskPlan(
                round(target1),
                round(target2),
                round(dynamicStop),
                round(target3),
                state,
                note,
                evidence,
                warnings,
                exitNow
        );
    }

    private double averageCandleVolume(List<PositionChartCandle> candles) {
        if (candles == null || candles.size() < 2) {
            return 0;
        }
        return candles.subList(0, candles.size() - 1).stream()
                .mapToLong(PositionChartCandle::volume)
                .average()
                .orElse(0);
    }

    private int countRecentCandles(List<PositionChartCandle> candles, boolean green) {
        int count = 0;
        for (PositionChartCandle candle : candles) {
            if (green && candle.close() >= candle.open()) {
                count++;
            }
            if (!green && candle.close() < candle.open()) {
                count++;
            }
        }
        return count;
    }

    private int countClosesAround(List<PositionChartCandle> candles, double level, boolean above) {
        if (level <= 0) {
            return 0;
        }
        int count = 0;
        for (PositionChartCandle candle : candles) {
            if (above && candle.close() >= level) {
                count++;
            }
            if (!above && candle.close() < level) {
                count++;
            }
        }
        return count;
    }

    private double lastPatternRiskLevel(List<PositionChartCandle> candles, boolean bearishPattern) {
        if (candles == null || candles.isEmpty()) {
            return bearishPattern ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }
        PositionChartCandle last = candles.get(candles.size() - 1);
        return bearishPattern ? last.low() : last.high();
    }

    private double highestBelow(double currentPrice, double... values) {
        double best = 0;
        for (double value : values) {
            if (value > 0 && value < currentPrice && value > best) {
                best = value;
            }
        }
        return best;
    }

    private double lowestAbove(double currentPrice, double... values) {
        double best = 0;
        for (double value : values) {
            if (value > currentPrice && (best == 0 || value < best)) {
                best = value;
            }
        }
        return best;
    }

    private IntradayAgentContext reviewContext(MarketContext marketContext, IntradaySnapshot snapshot, OpenPositionItem position, int technicalScore, int volumeScore, int riskScore) {
        return new IntradayAgentContext(
                marketContext,
                snapshot,
                1,
                position.side(),
                technicalScore,
                volumeScore,
                riskScore,
                "Open Position Review",
                marketContext.sourceStatus(),
                "live"
        );
    }

    private PositionIntradayHealth intradayHealth(OpenPositionItem position, IntradaySnapshot snapshot, ZerodhaQuoteResponse quote, PositionIntradayHealth previousHealth, String exchange, OffsetDateTime now) {
        double dayChangePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
        double openGapPercent = percent(snapshot.open() - snapshot.previousClose(), snapshot.previousClose());
        double range = snapshot.high() - snapshot.low();
        double dayRangePositionPercent = range <= 0 ? 50 : (snapshot.currentPrice() - snapshot.low()) / range * 100;
        double distanceFromVwapPercent = percent(snapshot.currentPrice() - snapshot.vwap(), snapshot.vwap());
        Double quotePreviousClose = quote == null ? null : quote.close();
        Double netChange = resolvedNetChange(snapshot, quote);
        Double exchangeAveragePrice = quote == null ? null : quote.averagePrice();
        Double vwapSanityGapPercent = exchangeAveragePrice == null || exchangeAveragePrice <= 0
                ? null
                : percent(snapshot.vwap() - exchangeAveragePrice, exchangeAveragePrice);
        String emaTrendState = snapshot.ema9() >= snapshot.ema20() ? "EMA9 above EMA20" : "EMA9 below EMA20";
        String priceTrendState = priceTrendState(snapshot);
        String volumeShockLabel = volumeShockLabel(snapshot.relativeVolume());
        HistoricalTrendMetrics trendMetrics = historicalTrendMetrics(snapshot, quote, exchange);

        ZerodhaQuoteResponse.DepthLevel bestBidLevel = bestLevel(quote == null ? List.of() : quote.depthBuy());
        ZerodhaQuoteResponse.DepthLevel bestAskLevel = bestLevel(quote == null ? List.of() : quote.depthSell());
        Double bestBid = bestBidLevel == null ? null : bestBidLevel.price();
        Double bestAsk = bestAskLevel == null ? null : bestAskLevel.price();
        Double spreadPercent = bestBid == null || bestAsk == null || snapshot.currentPrice() <= 0
                ? null
                : (bestAsk - bestBid) / snapshot.currentPrice() * 100;
        Long buyDepthQuantity = depthQuantity(quote == null ? List.of() : quote.depthBuy());
        Long sellDepthQuantity = depthQuantity(quote == null ? List.of() : quote.depthSell());
        boolean hasBuyDepth = buyDepthQuantity != null && buyDepthQuantity > 0;
        boolean hasSellDepth = sellDepthQuantity != null && sellDepthQuantity > 0;
        Double orderBookImbalance = !hasBuyDepth || !hasSellDepth
                ? null
                : (buyDepthQuantity - sellDepthQuantity) * 100.0 / (buyDepthQuantity + sellDepthQuantity);
        OffsetDateTime quoteTimestamp = quote == null ? null : quote.timestamp();
        String quoteFreshness = quoteFreshness(quoteTimestamp, now);
        String orderBookSignal = orderBookSignal(orderBookImbalance, hasBuyDepth, hasSellDepth);
        String orderBookConfidence = orderBookConfidence(hasBuyDepth, hasSellDepth, quoteFreshness);
        Double lowerCircuitLimit = quote == null ? null : quote.lowerCircuitLimit();
        Double upperCircuitLimit = quote == null ? null : quote.upperCircuitLimit();
        Double distanceFromLowerCircuitPercent = lowerCircuitLimit == null || lowerCircuitLimit <= 0
                ? null
                : percent(snapshot.currentPrice() - lowerCircuitLimit, lowerCircuitLimit);
        Double distanceFromUpperCircuitPercent = upperCircuitLimit == null || upperCircuitLimit <= 0
                ? null
                : percent(upperCircuitLimit - snapshot.currentPrice(), snapshot.currentPrice());
        Long openInterest = quote == null ? null : quote.openInterest();
        Long previousOpenInterest = previousHealth == null ? null : previousHealth.openInterest();
        Long openInterestChange = openInterestChange(openInterest, previousOpenInterest);
        Double openInterestChangePercent = openInterestChangePercent(openInterestChange, previousOpenInterest);
        String futuresBuildUp = futuresBuildUp(dayChangePercent, openInterestChangePercent, openInterest);
        PositionTimelineMetrics timeline = timelineMetrics(position);

        List<String> warnings = new ArrayList<>();
        if ("stale".equalsIgnoreCase(quoteFreshness) || "unknown".equalsIgnoreCase(quoteFreshness)) {
            warnings.add("Quote timestamp is " + quoteFreshness + "; confirm live data before acting.");
        }
        if (spreadPercent != null && spreadPercent > 0.15) {
            warnings.add("Spread is wide at " + round(spreadPercent) + "%; liquidity risk is elevated.");
        }
        if (snapshot.relativeVolume() < 0.8) {
            warnings.add("Relative volume is below normal, so price moves may be less reliable.");
        }
        if (Math.abs(distanceFromVwapPercent) > 1.5) {
            warnings.add("Price is stretched " + round(distanceFromVwapPercent) + "% from VWAP.");
        }
        if (!hasBuyDepth || !hasSellDepth) {
            warnings.add("Order book depth is incomplete; do not treat buy/sell pressure as a strong signal.");
        } else if (orderBookImbalance != null && Math.abs(orderBookImbalance) > 35) {
            warnings.add("Order book imbalance is " + orderBookSignal + " at " + round(orderBookImbalance) + "%.");
        }
        if (vwapSanityGapPercent != null && Math.abs(vwapSanityGapPercent) > 0.75) {
            warnings.add("Computed VWAP differs from exchange average price by " + round(vwapSanityGapPercent) + "%.");
        }
        if (trendMetrics.warning() != null) {
            warnings.add(trendMetrics.warning());
        }
        if ("weakening".equalsIgnoreCase(timeline.momentumState())) {
            warnings.add(timeline.summary());
        }

        return new PositionIntradayHealth(
                round(snapshot.currentPrice()),
                round(snapshot.previousClose()),
                round(snapshot.open()),
                round(snapshot.high()),
                round(snapshot.low()),
                quotePreviousClose == null ? null : round(quotePreviousClose),
                netChange == null ? null : round(netChange),
                round(dayChangePercent),
                round(openGapPercent),
                round(dayRangePositionPercent),
                round(snapshot.vwap()),
                exchangeAveragePrice == null ? null : round(exchangeAveragePrice),
                vwapSanityGapPercent == null ? null : round(vwapSanityGapPercent),
                round(distanceFromVwapPercent),
                round(snapshot.ema9()),
                round(snapshot.ema20()),
                round(snapshot.rsi()),
                emaTrendState,
                priceTrendState,
                trendMetrics.atr() == null ? null : round(trendMetrics.atr()),
                trendMetrics.atrPercent() == null ? null : round(trendMetrics.atrPercent()),
                trendMetrics.atrStopDistance() == null ? null : round(trendMetrics.atrStopDistance()),
                trendMetrics.adx() == null ? null : round(trendMetrics.adx()),
                trendMetrics.plusDi() == null ? null : round(trendMetrics.plusDi()),
                trendMetrics.minusDi() == null ? null : round(trendMetrics.minusDi()),
                trendMetrics.trendStrengthLabel(),
                snapshot.volume(),
                snapshot.averageVolume(),
                round(snapshot.relativeVolume()),
                volumeShockLabel,
                quote == null ? null : quote.lastQuantity(),
                quote == null ? null : quote.buyQuantity(),
                quote == null ? null : quote.sellQuantity(),
                bestBid,
                bestBidLevel == null ? null : bestBidLevel.quantity(),
                bestBidLevel == null ? null : bestBidLevel.orders(),
                bestAsk,
                bestAskLevel == null ? null : bestAskLevel.quantity(),
                bestAskLevel == null ? null : bestAskLevel.orders(),
                spreadPercent == null ? null : round(spreadPercent),
                buyDepthQuantity,
                sellDepthQuantity,
                orderBookImbalance == null ? null : round(orderBookImbalance),
                orderBookSignal,
                orderBookConfidence,
                lowerCircuitLimit == null ? null : round(lowerCircuitLimit),
                upperCircuitLimit == null ? null : round(upperCircuitLimit),
                distanceFromLowerCircuitPercent == null ? null : round(distanceFromLowerCircuitPercent),
                distanceFromUpperCircuitPercent == null ? null : round(distanceFromUpperCircuitPercent),
                openInterest,
                quote == null ? null : quote.openInterestDayHigh(),
                quote == null ? null : quote.openInterestDayLow(),
                previousOpenInterest,
                openInterestChange,
                openInterestChangePercent == null ? null : round(openInterestChangePercent),
                futuresBuildUp,
                timeline.snapshotCount(),
                timeline.latestSnapshotAt(),
                timeline.oneMinuteChangePercent() == null ? null : round(timeline.oneMinuteChangePercent()),
                timeline.fiveMinuteChangePercent() == null ? null : round(timeline.fiveMinuteChangePercent()),
                timeline.highSinceOpen() == null ? null : round(timeline.highSinceOpen()),
                timeline.drawdownFromHighPercent() == null ? null : round(timeline.drawdownFromHighPercent()),
                timeline.risingMinuteCount(),
                timeline.fallingMinuteCount(),
                timeline.volumeTrend(),
                timeline.momentumState(),
                timeline.signal(),
                timeline.summary(),
                quoteTimestamp,
                quote == null ? null : quote.lastTradeTime(),
                quoteFreshness,
                warnings
        );
    }

    private List<String> healthEvidence(PositionIntradayHealth health) {
        if (health == null) {
            return List.of();
        }
        List<String> evidence = new ArrayList<>();
        evidence.add("Previous close: Rs " + round(health.previousClose()));
        if (health.netChange() != null) {
            evidence.add("Net change: Rs " + round(health.netChange()));
        }
        evidence.add("Day change: " + round(health.dayChangePercent()) + "%");
        evidence.add("Open gap: " + round(health.openGapPercent()) + "%");
        evidence.add("Day range position: " + round(health.dayRangePositionPercent()) + "%");
        if (health.exchangeAveragePrice() != null) {
            evidence.add("Exchange average price: Rs " + round(health.exchangeAveragePrice()));
        }
        if (health.vwapSanityGapPercent() != null) {
            evidence.add("Computed VWAP vs exchange average gap: " + round(health.vwapSanityGapPercent()) + "%");
        }
        evidence.add("Distance from VWAP: " + round(health.distanceFromVwapPercent()) + "%");
        evidence.add("EMA9: Rs " + round(health.ema9()));
        evidence.add("EMA20: Rs " + round(health.ema20()));
        evidence.add("RSI: " + round(health.rsi()));
        evidence.add("EMA trend: " + health.emaTrendState());
        evidence.add("Price trend: " + health.priceTrendState());
        if (health.atr() != null) {
            evidence.add("ATR: Rs " + round(health.atr()) + " (" + round(health.atrPercent()) + "%)");
        }
        if (health.adx() != null) {
            evidence.add("ADX trend strength: " + round(health.adx()) + " - " + health.trendStrengthLabel());
        }
        if (health.futuresBuildUp() != null && !health.futuresBuildUp().isBlank()) {
            evidence.add("F&O build-up: " + health.futuresBuildUp());
        }
        if (health.minuteSnapshotCount() > 0) {
            evidence.add("Minute history signal: " + health.minuteHistorySignal());
            evidence.add(health.minuteHistorySummary());
        }
        evidence.add("Volume shock: " + health.volumeShockLabel() + " (" + round(health.relativeVolume()) + "x)");
        if (health.spreadPercent() != null) {
            evidence.add("Bid/ask spread: " + round(health.spreadPercent()) + "%");
        }
        if (health.orderBookImbalancePercent() != null) {
            evidence.add("Order book: " + health.orderBookSignal() + " (" + round(health.orderBookImbalancePercent()) + "%, " + health.orderBookConfidence() + " confidence)");
        } else {
            evidence.add("Order book: " + health.orderBookSignal() + " (" + health.orderBookConfidence() + " confidence)");
        }
        evidence.add("Quote freshness: " + health.quoteFreshness());
        return evidence;
    }

    private List<String> zerodhaQuoteRawEvidence(ZerodhaQuoteResponse quote) {
        if (quote == null) {
            return List.of("Zerodha raw quote: unavailable");
        }
        List<String> evidence = new ArrayList<>();
        evidence.add("Zerodha instrument: " + quote.instrumentKey());
        if (quote.instrumentToken() != null) {
            evidence.add("Zerodha instrument token: " + quote.instrumentToken());
        }
        evidence.add("Zerodha quote status: " + quote.status() + " / " + quote.sourceStatus());
        if (quote.message() != null && !quote.message().isBlank()) {
            evidence.add("Zerodha quote message: " + quote.message());
        }
        if (!quote.depthBuy().isEmpty()) {
            evidence.add("Zerodha buy depth levels: " + depthLevelsText(quote.depthBuy()));
        }
        if (!quote.depthSell().isEmpty()) {
            evidence.add("Zerodha sell depth levels: " + depthLevelsText(quote.depthSell()));
        }
        return evidence;
    }

    private String depthLevelsText(List<ZerodhaQuoteResponse.DepthLevel> levels) {
        return levels.stream()
                .filter(level -> level.price() != null && level.price() > 0)
                .map(level -> "Rs " + round(level.price())
                        + " x " + (level.quantity() == null ? "-" : level.quantity())
                        + " (" + (level.orders() == null ? "-" : level.orders()) + " orders)")
                .toList()
                .toString();
    }

    private Long openInterestChange(Long openInterest, Long previousOpenInterest) {
        if (openInterest == null || openInterest <= 0 || previousOpenInterest == null || previousOpenInterest <= 0) {
            return null;
        }
        return openInterest - previousOpenInterest;
    }

    private Double openInterestChangePercent(Long openInterestChange, Long previousOpenInterest) {
        if (openInterestChange == null || previousOpenInterest == null || previousOpenInterest <= 0) {
            return null;
        }
        return percent(openInterestChange, previousOpenInterest);
    }

    private String futuresBuildUp(double priceChangePercent, Double openInterestChangePercent, Long openInterest) {
        if (openInterest == null || openInterest <= 0) {
            return "Not applicable for equity";
        }
        if (openInterestChangePercent == null) {
            return "Needs previous OI review";
        }
        if (priceChangePercent >= 0 && openInterestChangePercent >= 0) {
            return "Long buildup";
        }
        if (priceChangePercent < 0 && openInterestChangePercent >= 0) {
            return "Short buildup";
        }
        if (priceChangePercent >= 0) {
            return "Short covering";
        }
        return "Long unwinding";
    }

    private Double resolvedNetChange(IntradaySnapshot snapshot, ZerodhaQuoteResponse quote) {
        double referenceClose = quote != null && quote.close() != null && quote.close() > 0
                ? quote.close()
                : snapshot.previousClose();
        if (referenceClose <= 0) {
            return quote == null ? null : quote.netChange();
        }
        double computed = snapshot.currentPrice() - referenceClose;
        Double apiValue = quote == null ? null : quote.netChange();
        if (apiValue == null) {
            return computed;
        }
        boolean apiLooksZeroButPriceMoved = Math.abs(apiValue) < 0.005 && Math.abs(computed) >= 0.005;
        boolean apiLooksInconsistent = Math.abs(apiValue - computed) > Math.max(0.05, Math.abs(computed) * 0.20);
        return apiLooksZeroButPriceMoved || apiLooksInconsistent ? computed : apiValue;
    }

    private HistoricalTrendMetrics historicalTrendMetrics(IntradaySnapshot snapshot, ZerodhaQuoteResponse quote, String exchange) {
        try {
            String normalizedExchange = exchange == null || exchange.isBlank()
                    ? quote == null ? "NSE" : quote.exchange()
                    : exchange;
            StockCandlesResponse response = zerodhaHistoricalCandleService.candles(snapshot.symbol(), normalizedExchange, "5m", quote);
            if (response == null || !"live".equalsIgnoreCase(response.sourceStatus()) || response.candles().size() < 16) {
                return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Historical candles were unavailable, so ATR/ADX could not be calculated.");
            }
            return calculateTrendMetrics(response.candles(), snapshot.currentPrice());
        } catch (RuntimeException exception) {
            return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Historical candle trend metrics failed: " + safeError(exception));
        }
    }

    private HistoricalTrendMetrics calculateTrendMetrics(List<StockCandle> candles, double currentPrice) {
        int period = 14;
        if (candles == null || candles.size() <= period + 1) {
            return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Not enough candles for ATR/ADX.");
        }

        List<Double> trueRanges = new ArrayList<>();
        List<Double> plusDirectionalMoves = new ArrayList<>();
        List<Double> minusDirectionalMoves = new ArrayList<>();
        for (int index = 1; index < candles.size(); index++) {
            StockCandle current = candles.get(index);
            StockCandle previous = candles.get(index - 1);
            double highLow = current.high() - current.low();
            double highClose = Math.abs(current.high() - previous.close());
            double lowClose = Math.abs(current.low() - previous.close());
            trueRanges.add(Math.max(highLow, Math.max(highClose, lowClose)));

            double upMove = current.high() - previous.high();
            double downMove = previous.low() - current.low();
            plusDirectionalMoves.add(upMove > downMove && upMove > 0 ? upMove : 0);
            minusDirectionalMoves.add(downMove > upMove && downMove > 0 ? downMove : 0);
        }

        List<Double> dxValues = new ArrayList<>();
        Double latestAtr = null;
        Double latestPlusDi = null;
        Double latestMinusDi = null;
        for (int endExclusive = period; endExclusive <= trueRanges.size(); endExclusive++) {
            int start = endExclusive - period;
            double atr = average(trueRanges.subList(start, endExclusive));
            double plusDm = average(plusDirectionalMoves.subList(start, endExclusive));
            double minusDm = average(minusDirectionalMoves.subList(start, endExclusive));
            if (atr <= 0) {
                continue;
            }
            double plusDi = plusDm / atr * 100;
            double minusDi = minusDm / atr * 100;
            double diTotal = plusDi + minusDi;
            if (diTotal <= 0) {
                continue;
            }
            double dx = Math.abs(plusDi - minusDi) / diTotal * 100;
            dxValues.add(dx);
            latestAtr = atr;
            latestPlusDi = plusDi;
            latestMinusDi = minusDi;
        }

        if (latestAtr == null || dxValues.isEmpty()) {
            return new HistoricalTrendMetrics(null, null, null, null, null, null, "Unavailable", "Historical candles did not contain enough movement for ATR/ADX.");
        }

        int adxWindow = Math.min(period, dxValues.size());
        double adx = average(dxValues.subList(dxValues.size() - adxWindow, dxValues.size()));
        double atrPercent = currentPrice <= 0 ? 0 : latestAtr / currentPrice * 100;
        double atrStopDistance = latestAtr * 1.5;
        return new HistoricalTrendMetrics(
                latestAtr,
                atrPercent,
                atrStopDistance,
                adx,
                latestPlusDi,
                latestMinusDi,
                trendStrengthLabel(adx, latestPlusDi, latestMinusDi),
                null
        );
    }

    private double average(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        return values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private String trendStrengthLabel(double adx, double plusDi, double minusDi) {
        String direction = plusDi >= minusDi ? "bullish" : "bearish";
        if (adx >= 35) {
            return "Strong " + direction + " trend";
        }
        if (adx >= 25) {
            return "Trending " + direction;
        }
        if (adx >= 18) {
            return "Developing " + direction + " trend";
        }
        return "Choppy / weak trend";
    }

    private String priceTrendState(IntradaySnapshot snapshot) {
        if (snapshot.currentPrice() >= snapshot.vwap() && snapshot.currentPrice() >= snapshot.ema9() && snapshot.ema9() >= snapshot.ema20()) {
            return "Bullish continuation";
        }
        if (snapshot.currentPrice() <= snapshot.vwap() && snapshot.currentPrice() <= snapshot.ema9() && snapshot.ema9() <= snapshot.ema20()) {
            return "Bearish continuation";
        }
        if (snapshot.currentPrice() >= snapshot.vwap()) {
            return "Above VWAP, mixed EMA";
        }
        return "Below VWAP, mixed EMA";
    }

    private String volumeShockLabel(double relativeVolume) {
        if (relativeVolume >= 3.0) return "Extreme";
        if (relativeVolume >= 2.0) return "High";
        if (relativeVolume >= 1.2) return "Rising";
        if (relativeVolume >= 0.8) return "Normal";
        return "Weak";
    }

    private String orderBookSignal(Double imbalance, boolean hasBuyDepth, boolean hasSellDepth) {
        if (!hasBuyDepth && !hasSellDepth) return "Depth unavailable";
        if (!hasBuyDepth) return "Buyer depth missing";
        if (!hasSellDepth) return "Seller depth missing";
        if (imbalance == null) return "Unavailable";
        if (imbalance >= 25) return "Buyer pressure";
        if (imbalance <= -25) return "Seller pressure";
        return "Balanced";
    }

    private String orderBookConfidence(boolean hasBuyDepth, boolean hasSellDepth, String quoteFreshness) {
        if (!hasBuyDepth || !hasSellDepth) {
            return "Low - incomplete depth";
        }
        if ("live".equalsIgnoreCase(quoteFreshness) || "recent".equalsIgnoreCase(quoteFreshness)) {
            return "High";
        }
        return "Medium - stale quote";
    }

    private ZerodhaQuoteResponse.DepthLevel bestLevel(List<ZerodhaQuoteResponse.DepthLevel> levels) {
        if (levels == null || levels.isEmpty()) {
            return null;
        }
        return levels.stream()
                .filter(level -> level.price() != null && level.price() > 0)
                .findFirst()
                .orElse(null);
    }

    private Long depthQuantity(List<ZerodhaQuoteResponse.DepthLevel> levels) {
        if (levels == null || levels.isEmpty()) {
            return null;
        }
        return levels.stream()
                .map(ZerodhaQuoteResponse.DepthLevel::quantity)
                .filter(value -> value != null && value > 0)
                .mapToLong(Long::longValue)
                .sum();
    }

    private String quoteFreshness(OffsetDateTime quoteTimestamp, OffsetDateTime now) {
        if (quoteTimestamp == null) {
            return "unknown";
        }
        long seconds = Math.abs(Duration.between(quoteTimestamp, now).toSeconds());
        if (seconds <= 30) return "live";
        if (seconds <= 180) return "recent";
        return "stale";
    }

    private int riskScore(OpenPositionItem position, IntradaySnapshot snapshot) {
        double pnl = pnlPercent(position.side(), position.entryPrice(), snapshot.currentPrice());
        int score = 5;
        if (pnl >= 2.0) {
            score += 2;
        } else if (pnl >= 0.5) {
            score += 1;
        } else if (pnl <= -1.0) {
            score -= 2;
        }
        double rangePercent = percent(snapshot.high() - snapshot.low(), snapshot.currentPrice());
        if (rangePercent > 4.0) {
            score -= 1;
        }
        if (snapshot.rsi() > 75 || snapshot.rsi() < 25) {
            score -= 1;
        }
        return Math.max(1, Math.min(10, score));
    }

    private MarketContext safeMarketContext() {
        try {
            return marketDataProvider.marketContext();
        } catch (Exception exception) {
            return new MarketContext(
                    "Neutral",
                    "Medium",
                    "Buy",
                    0,
                    0,
                    0,
                    "Live market context unavailable; using position-level review only.",
                    0,
                    0,
                    0,
                    List.of(),
                    List.of(),
                    "unavailable",
                    OffsetDateTime.now()
            );
        }
    }

    private String snapshotSourceStatus() {
        return "live";
    }

    private OffsetDateTime nextReviewAt(OffsetDateTime now) {
        return now.plus(reviewDelay);
    }

    private String safeError(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    private OpenPositionItem map(ResultSet resultSet) throws SQLException {
        return new OpenPositionItem(
                resultSet.getLong("id"),
                resultSet.getString("scan_id"),
                resultSet.getString("symbol"),
                resultSet.getString("company_name"),
                resultSet.getString("sector"),
                resultSet.getString("exchange"),
                resultSet.getString("side"),
                resultSet.getString("status"),
                resultSet.getInt("quantity"),
                resultSet.getString("origin_action"),
                resultSet.getInt("origin_rank"),
                resultSet.getInt("origin_confidence"),
                resultSet.getDouble("entry_price"),
                resultSet.getDouble("target1"),
                resultSet.getDouble("target2"),
                resultSet.getDouble("stop_loss"),
                nullableDouble(resultSet, "current_price"),
                nullableDouble(resultSet, "pnl_percent"),
                resultSet.getString("suggestion_action"),
                resultSet.getString("suggestion_strength"),
                resultSet.getString("suggestion_summary"),
                readJsonList(resultSet, "review_evidence_json"),
                readJsonList(resultSet, "review_warnings_json"),
                resultSet.getString("source_status"),
                resultSet.getInt("review_count"),
                resultSet.getObject("opened_at", OffsetDateTime.class),
                resultSet.getObject("last_reviewed_at", OffsetDateTime.class),
                resultSet.getObject("next_review_at", OffsetDateTime.class),
                resultSet.getObject("closed_at", OffsetDateTime.class),
                resultSet.getString("last_error"),
                readBullishProbability(resultSet, "bullish_probability_json"),
                readIntradayHealth(resultSet, "intraday_health_json"),
                readDailyVolumeProfile(resultSet, "daily_volume_profile_json")
        );
    }

    private Double nullableDouble(ResultSet resultSet, String column) throws SQLException {
        double value = resultSet.getDouble(column);
        return resultSet.wasNull() ? null : value;
    }

    private Long nullableLong(ResultSet resultSet, String column) throws SQLException {
        long value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : value;
    }

    private BullishProbabilityCalculator.Result readBullishProbability(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, BullishProbabilityCalculator.Result.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private PositionIntradayHealth readIntradayHealth(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PositionIntradayHealth.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private PositionDailyVolumeProfile readDailyVolumeProfile(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PositionDailyVolumeProfile.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private BullishProbabilityCalculator.PreviousSnapshot loadPreviousSnapshot(long positionId) {
        String json = jdbcTemplate.queryForObject(
                "SELECT prev_snapshot_json FROM open_positions WHERE id = ?", String.class, positionId);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, BullishProbabilityCalculator.PreviousSnapshot.class);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private List<String> readJsonList(ResultSet resultSet, String column) throws SQLException {
        String json = resultSet.getString(column);
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException exception) {
            return List.of(json);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize open position review", exception);
        }
    }

    private double pnlPercent(String side, double entryPrice, double currentPrice) {
        if (entryPrice == 0) {
            return 0;
        }
        double raw = ((currentPrice - entryPrice) / entryPrice) * 100;
        return "SELL".equalsIgnoreCase(side) ? -raw : raw;
    }

    private double percent(double numerator, double denominator) {
        if (denominator == 0) {
            return 0;
        }
        return numerator / denominator * 100;
    }

    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record PositionAdvice(
            double pnlPercent,
            String suggestionAction,
            String suggestionStrength,
            String summary,
            List<String> warnings,
            List<String> evidence
    ) {
    }

    private record PositionRiskPlan(
            double target1,
            double target2,
            double stopLoss,
            double target3,
            String state,
            String note,
            List<String> evidence,
            List<String> warnings,
            boolean exitNow
    ) {
    }

    private record ManualEntryValidation(
            double entryPrice,
            Double livePrice,
            double driftPercent,
            String warning
    ) {
    }

    private record HistoricalTrendMetrics(
            Double atr,
            Double atrPercent,
            Double atrStopDistance,
            Double adx,
            Double plusDi,
            Double minusDi,
            String trendStrengthLabel,
            String warning
    ) {
    }

    private record VolumeAverage(Long average, int daysUsed) {
    }

    private record PositionMinuteSnapshot(
            OffsetDateTime snapshotMinute,
            double lastPrice,
            Double openPrice,
            Double highPrice,
            Double lowPrice,
            Double previousClose,
            Long volume,
            Double averagePrice,
            Long buyQuantity,
            Long sellQuantity,
            Long openInterest,
            OffsetDateTime quoteTimestamp
    ) {
    }

    private record PositionTimelineMetrics(
            int snapshotCount,
            OffsetDateTime latestSnapshotAt,
            Double oneMinuteChangePercent,
            Double fiveMinuteChangePercent,
            Double highSinceOpen,
            Double drawdownFromHighPercent,
            int risingMinuteCount,
            int fallingMinuteCount,
            String volumeTrend,
            String momentumState,
            String signal,
            String summary
    ) {
        static PositionTimelineMetrics empty() {
            return new PositionTimelineMetrics(
                    0,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    "warming-up",
                    "warming-up",
                    "History is warming up",
                    "Minute history is warming up."
            );
        }
    }
}
