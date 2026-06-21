package com.aiceo.ism.market;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.aiceo.ism.stocks.Stock;

@Repository
public class ZerodhaInstrumentRepository {
    private final JdbcTemplate jdbcTemplate;

    public ZerodhaInstrumentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void replaceExchange(String exchange, List<ZerodhaInstrument> instruments) {
        jdbcTemplate.update("DELETE FROM zerodha_instruments WHERE exchange = ?", exchange);
        for (ZerodhaInstrument instrument : instruments) {
            jdbcTemplate.update("""
                    INSERT INTO zerodha_instruments (
                        exchange, tradingsymbol, instrument_token, exchange_token, name,
                        last_price, expiry, strike, tick_size, lot_size, instrument_type,
                        segment, synced_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    instrument.exchange(),
                    instrument.tradingsymbol(),
                    instrument.instrumentToken(),
                    instrument.exchangeToken(),
                    instrument.name(),
                    instrument.lastPrice(),
                    instrument.expiry(),
                    instrument.strike(),
                    instrument.tickSize(),
                    instrument.lotSize(),
                    instrument.instrumentType(),
                    instrument.segment(),
                    instrument.syncedAt()
            );
        }
    }

    public Optional<ZerodhaInstrument> find(String exchange, String tradingsymbol) {
        return jdbcTemplate.query("""
                SELECT exchange, tradingsymbol, instrument_token, exchange_token, name,
                       last_price, expiry, strike, tick_size, lot_size, instrument_type,
                       segment, synced_at
                FROM zerodha_instruments
                WHERE exchange = ? AND tradingsymbol = ?
                """, (resultSet, rowNumber) -> map(resultSet), exchange, tradingsymbol).stream().findFirst();
    }

    public List<Stock> listEquityStocks(String exchange, int limit) {
        return jdbcTemplate.query("""
                SELECT tradingsymbol, name
                FROM zerodha_instruments
                WHERE exchange = ?
                  AND instrument_type = 'EQ'
                  AND segment = ?
                  AND name IS NOT NULL
                  AND name <> ''
                  AND tradingsymbol NOT LIKE '0%'
                  AND tradingsymbol NOT LIKE '1%'
                  AND tradingsymbol NOT LIKE '2%'
                  AND tradingsymbol NOT LIKE '3%'
                  AND tradingsymbol NOT LIKE '4%'
                  AND tradingsymbol NOT LIKE '5%'
                  AND tradingsymbol NOT LIKE '6%'
                  AND tradingsymbol NOT LIKE '7%'
                  AND tradingsymbol NOT LIKE '8%'
                  AND tradingsymbol NOT LIKE '9%'
                  AND (tradingsymbol NOT LIKE '%-%' OR tradingsymbol IN ('BAJAJ-AUTO', 'MCDOWELL-N'))
                ORDER BY
                  CASE tradingsymbol
                    WHEN 'RELIANCE' THEN 0
                    WHEN 'TCS' THEN 1
                    WHEN 'HDFCBANK' THEN 2
                    WHEN 'ICICIBANK' THEN 3
                    WHEN 'INFY' THEN 4
                    WHEN 'LT' THEN 5
                    WHEN 'SBIN' THEN 6
                    WHEN 'BHARTIARTL' THEN 7
                    WHEN 'TATAMOTORS' THEN 8
                    WHEN 'SUNPHARMA' THEN 9
                    ELSE 1000
                  END,
                  tradingsymbol
                LIMIT ?
                """, (resultSet, rowNumber) -> new Stock(
                resultSet.getString("tradingsymbol"),
                stockName(resultSet.getString("tradingsymbol"), resultSet.getString("name")),
                "NSE Equity"
        ), exchange, exchange, Math.max(1, limit));
    }

    public List<Stock> listLiquidEquityStocks(String exchange, int limit) {
        int normalizedLimit = Math.max(1, limit);
        Map<String, Integer> priority = new LinkedHashMap<>();
        for (int index = 0; index < LiquidStockUniverse.SYMBOLS.size(); index++) {
            priority.put(LiquidStockUniverse.SYMBOLS.get(index), index);
        }

        String placeholders = String.join(", ", LiquidStockUniverse.SYMBOLS.stream().map(symbol -> "?").toList());
        List<Object> parameters = new ArrayList<>();
        parameters.add(exchange);
        parameters.add(exchange);
        parameters.addAll(LiquidStockUniverse.SYMBOLS);

        List<Stock> stocks = jdbcTemplate.query("""
                SELECT tradingsymbol, name
                FROM zerodha_instruments
                WHERE exchange = ?
                  AND instrument_type = 'EQ'
                  AND segment = ?
                  AND tradingsymbol IN (%s)
                """.formatted(placeholders), (resultSet, rowNumber) -> {
                    String symbol = resultSet.getString("tradingsymbol");
                    return new Stock(
                            symbol,
                            stockName(symbol, resultSet.getString("name")),
                            LiquidStockUniverse.sector(symbol)
                    );
                }, parameters.toArray());

        return stocks.stream()
                .sorted(Comparator.comparingInt(stock -> priority.getOrDefault(stock.symbol(), Integer.MAX_VALUE)))
                .limit(normalizedLimit)
                .toList();
    }

    public int count(String exchange) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM zerodha_instruments WHERE exchange = ?",
                Integer.class,
                exchange
        );
        return count == null ? 0 : count;
    }

    public OffsetDateTime lastSyncedAt(String exchange) {
        return jdbcTemplate.query("""
                SELECT MAX(synced_at) AS synced_at
                FROM zerodha_instruments
                WHERE exchange = ?
                """, resultSet -> resultSet.next() ? resultSet.getObject("synced_at", OffsetDateTime.class) : null, exchange);
    }

    private ZerodhaInstrument map(ResultSet resultSet) throws SQLException {
        return new ZerodhaInstrument(
                resultSet.getString("exchange"),
                resultSet.getString("tradingsymbol"),
                resultSet.getLong("instrument_token"),
                resultSet.getString("exchange_token"),
                resultSet.getString("name"),
                resultSet.getDouble("last_price"),
                resultSet.getString("expiry"),
                resultSet.getDouble("strike"),
                resultSet.getDouble("tick_size"),
                resultSet.getInt("lot_size"),
                resultSet.getString("instrument_type"),
                resultSet.getString("segment"),
                resultSet.getObject("synced_at", OffsetDateTime.class)
        );
    }

    private String stockName(String symbol, String name) {
        if (name == null || name.isBlank()) {
            return symbol;
        }
        return name;
    }
}
