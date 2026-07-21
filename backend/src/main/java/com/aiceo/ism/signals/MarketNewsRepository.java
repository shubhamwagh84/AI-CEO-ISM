package com.aiceo.ism.signals;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class MarketNewsRepository {
    private final JdbcTemplate jdbcTemplate;

    public MarketNewsRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int insertIgnore(MarketNewsItem item) {
        return jdbcTemplate.update("""
                MERGE INTO market_news (
                    id, provider, symbol, company_name, sector, title, summary,
                    source_name, source_url, published_at, collected_at, freshness,
                    sentiment, news_type, news_type_label, impact, importance, raw_json
                )
                KEY(id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                item.id(),
                item.provider(),
                item.symbol(),
                item.companyName(),
                item.sector(),
                item.title(),
                item.summary(),
                item.sourceName(),
                item.sourceUrl(),
                item.publishedAt(),
                item.collectedAt(),
                item.freshness(),
                item.sentiment(),
                item.newsType(),
                item.newsTypeLabel(),
                item.impact(),
                item.importance(),
                item.rawJson()
        );
    }

    public List<MarketNewsItem> latestSince(OffsetDateTime since, int limit) {
        return jdbcTemplate.query("""
                SELECT * FROM market_news
                WHERE published_at >= ?
                ORDER BY published_at DESC, importance DESC
                LIMIT ?
                """, (rs, row) -> map(rs), since, Math.max(1, limit));
    }

    public List<MarketNewsItem> latestForSymbols(List<String> symbols, OffsetDateTime since, int limit) {
        if (symbols == null || symbols.isEmpty()) {
            return latestSince(since, limit);
        }
        String placeholders = String.join(",", symbols.stream().map(symbol -> "?").toList());
        Object[] args = new Object[symbols.size() + 2];
        for (int index = 0; index < symbols.size(); index++) {
            args[index] = symbols.get(index);
        }
        args[symbols.size()] = since;
        args[symbols.size() + 1] = Math.max(1, limit);
        return jdbcTemplate.query("""
                SELECT * FROM market_news
                WHERE symbol IN (%s) AND published_at >= ?
                ORDER BY published_at DESC, importance DESC
                LIMIT ?
                """.formatted(placeholders), (rs, row) -> map(rs), args);
    }

    public Optional<OffsetDateTime> latestCollectedAt() {
        return jdbcTemplate.query("""
                SELECT MAX(collected_at) AS latest_collected_at
                FROM market_news
                """, (rs, row) -> rs.getObject("latest_collected_at", OffsetDateTime.class)).stream().findFirst();
    }

    private MarketNewsItem map(ResultSet rs) throws SQLException {
        return new MarketNewsItem(
                rs.getString("id"),
                rs.getString("provider"),
                rs.getString("symbol"),
                rs.getString("company_name"),
                rs.getString("sector"),
                rs.getString("title"),
                rs.getString("summary"),
                rs.getString("source_name"),
                rs.getString("source_url"),
                rs.getObject("published_at", OffsetDateTime.class),
                rs.getObject("collected_at", OffsetDateTime.class),
                rs.getString("freshness"),
                rs.getString("sentiment"),
                rs.getString("news_type"),
                rs.getString("news_type_label"),
                rs.getString("impact"),
                rs.getInt("importance"),
                rs.getString("raw_json")
        );
    }
}
