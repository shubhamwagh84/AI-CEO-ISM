package com.aiceo.ism.stocks;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class StockHistoryService {
    private final JdbcTemplate jdbcTemplate;

    public StockHistoryService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public StockHistoryResult history(String symbol) {
        String normalizedSymbol = symbol.trim().toUpperCase();
        List<StockHistoryAppearance> appearances = jdbcTemplate.query("""
                SELECT so.scan_id, sr.last_updated AS scan_time, sr.command,
                       so.rank, so.symbol, so.company_name, so.sector, so.action,
                       so.current_price, so.confidence, so.risk_level, so.qa_status, so.reason
                FROM scan_opportunities so
                JOIN scan_runs sr ON sr.scan_id = so.scan_id
                WHERE UPPER(so.symbol) = ?
                ORDER BY sr.last_updated DESC, so.rank ASC
                LIMIT 20
                """, (resultSet, rowNumber) -> new StockHistoryAppearance(
                resultSet.getString("scan_id"),
                resultSet.getObject("scan_time", java.time.OffsetDateTime.class),
                resultSet.getString("command"),
                resultSet.getInt("rank"),
                resultSet.getString("symbol"),
                resultSet.getString("company_name"),
                resultSet.getString("sector"),
                resultSet.getString("action"),
                resultSet.getDouble("current_price"),
                resultSet.getInt("confidence"),
                resultSet.getString("risk_level"),
                resultSet.getString("qa_status"),
                resultSet.getString("reason")
        ), normalizedSymbol);

        if (appearances.isEmpty()) {
            return emptyResult(normalizedSymbol);
        }

        StockHistoryAppearance latest = appearances.get(0);
        int appearancesCount = countAppearances(normalizedSymbol);
        double averageConfidence = round(averageConfidence(normalizedSymbol));
        int bestConfidence = bestConfidence(normalizedSymbol);

        return new StockHistoryResult(
                latest.symbol(),
                latest.companyName(),
                latest.sector(),
                appearancesCount,
                latest.action(),
                latest.confidence(),
                averageConfidence,
                bestConfidence,
                actionSplit(normalizedSymbol),
                latest.scanTime(),
                appearances
        );
    }

    public List<StockHistorySummaryItem> summary() {
        return jdbcTemplate.query("""
                SELECT symbol, company_name, sector,
                       COUNT(*) AS appearances,
                       ROUND(AVG(confidence), 1) AS average_confidence,
                       MAX(confidence) AS best_confidence,
                       SUM(CASE WHEN action = 'BUY' THEN 1 ELSE 0 END) AS buy_count,
                       SUM(CASE WHEN action = 'SELL' THEN 1 ELSE 0 END) AS sell_count,
                       SUM(CASE WHEN action = 'WATCH' THEN 1 ELSE 0 END) AS watch_count,
                       SUM(CASE WHEN action = 'AVOID' THEN 1 ELSE 0 END) AS avoid_count,
                       (
                           SELECT so2.action
                           FROM scan_opportunities so2
                           JOIN scan_runs sr2 ON sr2.scan_id = so2.scan_id
                           WHERE so2.symbol = so.symbol
                           ORDER BY sr2.last_updated DESC, so2.rank ASC
                           LIMIT 1
                       ) AS latest_action,
                       (
                           SELECT so2.confidence
                           FROM scan_opportunities so2
                           JOIN scan_runs sr2 ON sr2.scan_id = so2.scan_id
                           WHERE so2.symbol = so.symbol
                           ORDER BY sr2.last_updated DESC, so2.rank ASC
                           LIMIT 1
                       ) AS latest_confidence,
                       (
                           SELECT sr2.last_updated
                           FROM scan_opportunities so2
                           JOIN scan_runs sr2 ON sr2.scan_id = so2.scan_id
                           WHERE so2.symbol = so.symbol
                           ORDER BY sr2.last_updated DESC, so2.rank ASC
                           LIMIT 1
                       ) AS latest_scan_time
                FROM scan_opportunities so
                GROUP BY symbol, company_name, sector
                ORDER BY appearances DESC, average_confidence DESC, best_confidence DESC, symbol ASC
                LIMIT 10
                """, (resultSet, rowNumber) -> new StockHistorySummaryItem(
                resultSet.getString("symbol"),
                resultSet.getString("company_name"),
                resultSet.getString("sector"),
                resultSet.getInt("appearances"),
                resultSet.getString("latest_action"),
                resultSet.getInt("latest_confidence"),
                resultSet.getDouble("average_confidence"),
                resultSet.getInt("best_confidence"),
                actionSplit(
                        resultSet.getInt("buy_count"),
                        resultSet.getInt("sell_count"),
                        resultSet.getInt("watch_count"),
                        resultSet.getInt("avoid_count")
                ),
                resultSet.getObject("latest_scan_time", java.time.OffsetDateTime.class)
        ));
    }

    private StockHistoryResult emptyResult(String symbol) {
        return new StockHistoryResult(
                symbol,
                "",
                "",
                0,
                "-",
                0,
                0,
                0,
                baseActionSplit(),
                null,
                List.of()
        );
    }

    private int countAppearances(String symbol) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM scan_opportunities WHERE UPPER(symbol) = ?",
                Integer.class,
                symbol
        );
        return count == null ? 0 : count;
    }

    private double averageConfidence(String symbol) {
        Double average = jdbcTemplate.queryForObject(
                "SELECT AVG(confidence) FROM scan_opportunities WHERE UPPER(symbol) = ?",
                Double.class,
                symbol
        );
        return average == null ? 0 : average;
    }

    private int bestConfidence(String symbol) {
        Integer best = jdbcTemplate.queryForObject(
                "SELECT MAX(confidence) FROM scan_opportunities WHERE UPPER(symbol) = ?",
                Integer.class,
                symbol
        );
        return best == null ? 0 : best;
    }

    private Map<String, Integer> actionSplit(String symbol) {
        Map<String, Integer> split = baseActionSplit();
        jdbcTemplate.query("""
                SELECT action, COUNT(*) AS total
                FROM scan_opportunities
                WHERE UPPER(symbol) = ?
                GROUP BY action
                """, resultSet -> {
            split.put(resultSet.getString("action"), resultSet.getInt("total"));
        }, symbol);
        return split;
    }

    private Map<String, Integer> baseActionSplit() {
        Map<String, Integer> split = new LinkedHashMap<>();
        split.put("BUY", 0);
        split.put("SELL", 0);
        split.put("WATCH", 0);
        split.put("AVOID", 0);
        return split;
    }

    private Map<String, Integer> actionSplit(int buyCount, int sellCount, int watchCount, int avoidCount) {
        Map<String, Integer> split = baseActionSplit();
        split.put("BUY", buyCount);
        split.put("SELL", sellCount);
        split.put("WATCH", watchCount);
        split.put("AVOID", avoidCount);
        return split;
    }

    private double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
