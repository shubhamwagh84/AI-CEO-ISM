package com.aiceo.ism.market;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BrokerSessionRepository {
    private final JdbcTemplate jdbcTemplate;
    private final TokenCipher tokenCipher;

    public BrokerSessionRepository(JdbcTemplate jdbcTemplate, TokenCipher tokenCipher) {
        this.jdbcTemplate = jdbcTemplate;
        this.tokenCipher = tokenCipher;
    }

    public void save(String provider, ZerodhaSessionData data, String rawProfileJson) {
        EncryptedToken encryptedToken = tokenCipher.encrypt(data.accessToken());
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update("""
                MERGE INTO broker_sessions (
                    provider, encrypted_access_token, token_nonce, public_token, user_id,
                    user_name, broker, connected_at, updated_at, raw_profile_json
                )
                KEY(provider)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                provider,
                encryptedToken.encryptedValue(),
                encryptedToken.nonce(),
                data.publicToken(),
                data.userId(),
                data.userName(),
                data.broker(),
                now,
                now,
                rawProfileJson
        );
    }

    public Optional<BrokerSession> find(String provider) {
        return jdbcTemplate.query("""
                SELECT provider, encrypted_access_token, token_nonce, public_token, user_id,
                       user_name, broker, connected_at, updated_at
                FROM broker_sessions
                WHERE provider = ?
                """, (resultSet, rowNumber) -> map(resultSet), provider).stream().findFirst();
    }

    public boolean exists(String provider) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM broker_sessions WHERE provider = ?",
                Integer.class,
                provider
        );
        return count != null && count > 0;
    }

    public void delete(String provider) {
        jdbcTemplate.update("DELETE FROM broker_sessions WHERE provider = ?", provider);
    }

    private BrokerSession map(ResultSet resultSet) throws SQLException {
        return new BrokerSession(
                resultSet.getString("provider"),
                tokenCipher.decrypt(resultSet.getString("encrypted_access_token"), resultSet.getString("token_nonce")),
                resultSet.getString("public_token"),
                resultSet.getString("user_id"),
                resultSet.getString("user_name"),
                resultSet.getString("broker"),
                resultSet.getObject("connected_at", OffsetDateTime.class),
                resultSet.getObject("updated_at", OffsetDateTime.class)
        );
    }
}
