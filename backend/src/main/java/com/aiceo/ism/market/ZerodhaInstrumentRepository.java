package com.aiceo.ism.market;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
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

    public Optional<ZerodhaInstrument> nearestFutureForSymbol(String symbol) {
        String normalized = symbol == null ? "" : symbol.trim().toUpperCase();
        if (normalized.isBlank()) {
            return Optional.empty();
        }
        LocalDate today = LocalDate.now();
        return jdbcTemplate.query("""
                SELECT exchange, tradingsymbol, instrument_token, exchange_token, name,
                       last_price, expiry, strike, tick_size, lot_size, instrument_type,
                       segment, synced_at
                FROM zerodha_instruments
                WHERE exchange = 'NFO'
                  AND instrument_type = 'FUT'
                  AND segment = 'NFO-FUT'
                  AND (UPPER(name) = ? OR UPPER(tradingsymbol) LIKE ?)
                """, (resultSet, rowNumber) -> map(resultSet), normalized, normalized + "%").stream()
                .filter(instrument -> expiryDate(instrument.expiry()).map(date -> !date.isBefore(today)).orElse(true))
                .min(Comparator
                        .comparing((ZerodhaInstrument instrument) -> expiryDate(instrument.expiry()).orElse(LocalDate.MAX))
                        .thenComparing(ZerodhaInstrument::tradingsymbol));
    }

    public List<ZerodhaInstrument> activeOptionsForSymbol(String symbol) {
        String normalized = symbol == null ? "" : symbol.trim().toUpperCase();
        if (normalized.isBlank()) {
            return List.of();
        }
        LocalDate today = LocalDate.now();
        return jdbcTemplate.query("""
                SELECT exchange, tradingsymbol, instrument_token, exchange_token, name,
                       last_price, expiry, strike, tick_size, lot_size, instrument_type,
                       segment, synced_at
                FROM zerodha_instruments
                WHERE exchange = 'NFO'
                  AND instrument_type IN ('CE', 'PE')
                  AND segment = 'NFO-OPT'
                  AND (UPPER(name) = ? OR UPPER(tradingsymbol) LIKE ?)
                ORDER BY expiry, strike, instrument_type
                """, (resultSet, rowNumber) -> map(resultSet), normalized, normalized + "%").stream()
                .filter(instrument -> expiryDate(instrument.expiry()).map(date -> !date.isBefore(today)).orElse(false))
                .toList();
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
                ORDER BY tradingsymbol
                LIMIT ?
                """, (resultSet, rowNumber) -> new Stock(
                resultSet.getString("tradingsymbol"),
                stockName(resultSet.getString("tradingsymbol"), resultSet.getString("name")),
                LiquidStockUniverse.sector(resultSet.getString("tradingsymbol")),
                exchange
        ), exchange, exchange, Math.max(1, limit));
    }

    public List<Stock> listAllEquityStocks(String exchange) {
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
                ORDER BY tradingsymbol
                """, (resultSet, rowNumber) -> new Stock(
                resultSet.getString("tradingsymbol"),
                stockName(resultSet.getString("tradingsymbol"), resultSet.getString("name")),
                LiquidStockUniverse.sector(resultSet.getString("tradingsymbol")),
                exchange
        ), exchange, exchange);
    }

    public List<Stock> searchEquityStocks(String query, int limit) {
        String normalizedQuery = query == null ? "" : query.trim().toUpperCase();
        if (normalizedQuery.length() < 2) {
            return List.of();
        }
        String contains = "%" + normalizedQuery + "%";
        String prefix = normalizedQuery + "%";
        int normalizedLimit = Math.max(1, Math.min(50, limit));
        try {
            return jdbcTemplate.query("""
                    SELECT exchange, tradingsymbol, name,
                           CASE
                             WHEN UPPER(tradingsymbol) = ? THEN 0
                             WHEN UPPER(tradingsymbol) LIKE ? THEN 1
                             WHEN UPPER(name) LIKE ? THEN 2
                             ELSE 3
                           END AS match_rank,
                           CASE WHEN exchange = 'NSE' THEN 0 ELSE 1 END AS exchange_rank
                    FROM zerodha_instruments
                    WHERE exchange IN ('NSE', 'BSE')
                      AND instrument_type = 'EQ'
                      AND name IS NOT NULL
                      AND name <> ''
                      AND (UPPER(tradingsymbol) LIKE ? OR UPPER(name) LIKE ?)
                    ORDER BY match_rank, exchange_rank, tradingsymbol
                    LIMIT ?
                    """, (resultSet, rowNumber) -> new Stock(
                    resultSet.getString("tradingsymbol"),
                    stockName(resultSet.getString("tradingsymbol"), resultSet.getString("name")),
                    LiquidStockUniverse.sector(resultSet.getString("tradingsymbol")),
                    resultSet.getString("exchange")
            ), normalizedQuery, prefix, prefix, contains, contains, normalizedLimit);
        } catch (DataAccessException exception) {
            throw new IllegalStateException("Unable to search Zerodha instruments. Sync instruments from Settings and try again. Detail: " + exception.getMostSpecificCause().getMessage(), exception);
        }
    }

    public List<Stock> findEquityStocksBySymbols(List<String> symbols) {
        if (symbols == null || symbols.isEmpty()) {
            return List.of();
        }
        Set<String> normalizedSymbols = new LinkedHashSet<>();
        for (String symbol : symbols) {
            String normalized = symbol == null ? "" : symbol.trim().toUpperCase();
            if (!normalized.isBlank()) {
                normalizedSymbols.add(normalized);
            }
        }
        if (normalizedSymbols.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", normalizedSymbols.stream().map(symbol -> "?").toList());
        List<Object> args = new java.util.ArrayList<>(normalizedSymbols);
        return jdbcTemplate.query("""
                SELECT exchange, tradingsymbol, name
                FROM zerodha_instruments
                WHERE exchange IN ('NSE', 'BSE')
                  AND instrument_type = 'EQ'
                  AND UPPER(tradingsymbol) IN (""" + placeholders + """
                  )
                ORDER BY CASE WHEN exchange = 'NSE' THEN 0 ELSE 1 END, tradingsymbol
                """, (resultSet, rowNumber) -> new Stock(
                resultSet.getString("tradingsymbol"),
                stockName(resultSet.getString("tradingsymbol"), resultSet.getString("name")),
                LiquidStockUniverse.sector(resultSet.getString("tradingsymbol")),
                resultSet.getString("exchange")
        ), args.toArray());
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

    private Optional<LocalDate> expiryDate(String expiry) {
        if (expiry == null || expiry.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(expiry.trim()));
        } catch (Exception exception) {
            return Optional.empty();
        }
    }

    private String stockName(String symbol, String name) {
        if (name == null || name.isBlank()) {
            return symbol;
        }
        return name;
    }
}
