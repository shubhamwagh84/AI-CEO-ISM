package com.aiceo.ism.signals;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OfficialAnnouncementRepository {
    private final JdbcTemplate jdbcTemplate;

    public OfficialAnnouncementRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void upsert(OfficialAnnouncement announcement) {
        jdbcTemplate.update("""
                MERGE INTO official_announcements (
                    id, symbol, title, source_name, source_url, published_at, category,
                    summary, source_status, freshness, ingested_at
                )
                KEY (id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                announcement.id(),
                announcement.symbol(),
                announcement.title(),
                announcement.sourceName(),
                announcement.sourceUrl(),
                announcement.publishedAt(),
                announcement.category(),
                announcement.summary(),
                announcement.sourceStatus(),
                announcement.freshness(),
                announcement.ingestedAt()
        );
    }

    public void delete(String id) {
        jdbcTemplate.update("DELETE FROM official_announcements WHERE id = ?", id);
    }

    public List<OfficialAnnouncement> findRecent(String symbol, int limit) {
        return jdbcTemplate.query("""
                SELECT id, symbol, title, source_name, source_url, published_at, category,
                       summary, source_status, freshness, ingested_at
                FROM official_announcements
                WHERE symbol = ?
                ORDER BY published_at DESC
                LIMIT ?
                """, (resultSet, rowNumber) -> map(resultSet), symbol.toUpperCase(), Math.max(1, limit));
    }

    public List<OfficialAnnouncement> findFreshForSymbols(List<String> symbols, int maxAgeHours) {
        if (symbols.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", symbols.stream().map(symbol -> "?").toList());
        Object[] params = new Object[symbols.size() + 1];
        for (int index = 0; index < symbols.size(); index++) {
            params[index] = symbols.get(index).toUpperCase();
        }
        params[symbols.size()] = OffsetDateTime.now().minusHours(Math.max(1, maxAgeHours));
        return jdbcTemplate.query("""
                SELECT id, symbol, title, source_name, source_url, published_at, category,
                       summary, source_status, freshness, ingested_at
                FROM official_announcements
                WHERE symbol IN (%s)
                  AND published_at >= ?
                ORDER BY published_at DESC
                """.formatted(placeholders), (resultSet, rowNumber) -> map(resultSet), params);
    }

    private OfficialAnnouncement map(ResultSet resultSet) throws SQLException {
        return new OfficialAnnouncement(
                resultSet.getString("id"),
                resultSet.getString("symbol"),
                resultSet.getString("title"),
                resultSet.getString("source_name"),
                resultSet.getString("source_url"),
                resultSet.getObject("published_at", OffsetDateTime.class),
                resultSet.getString("category"),
                resultSet.getString("summary"),
                resultSet.getString("source_status"),
                resultSet.getString("freshness"),
                resultSet.getObject("ingested_at", OffsetDateTime.class)
        );
    }
}
