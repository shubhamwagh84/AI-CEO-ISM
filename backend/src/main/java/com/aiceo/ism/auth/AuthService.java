package com.aiceo.ism.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private static final String DEFAULT_TOKEN_SECRET = "dev-ai-ceo-ism-token-secret-change-before-production";
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String tokenSecret;
    private final JdbcTemplate jdbcTemplate;
    private final RowMapper<AppUser> userRowMapper = (resultSet, rowNumber) -> new AppUser(
            resultSet.getObject("id", UUID.class),
            resultSet.getString("name"),
            resultSet.getString("email"),
            resultSet.getString("mobile"),
            resultSet.getString("passkey_hash"),
            UserRole.valueOf(resultSet.getString("role")),
            UserStatus.valueOf(resultSet.getString("status")),
            resultSet.getObject("created_at", OffsetDateTime.class),
            resultSet.getObject("updated_at", OffsetDateTime.class),
            resultSet.getObject("last_login_at", OffsetDateTime.class)
    );

    public AuthService(@Value("${app.auth-token-secret}") String tokenSecret, JdbcTemplate jdbcTemplate) {
        this.tokenSecret = tokenSecret == null || tokenSecret.isBlank() ? DEFAULT_TOKEN_SECRET : tokenSecret;
        this.jdbcTemplate = jdbcTemplate;
        seedUser("AI CEO Admin", "admin@aiceo.local", "9999999999", "423100", UserRole.ADMIN, "admin");
        removeNonAdminLoginUsers();
    }

    public LoginResponse login(String identity, String passkey) {
        AppUser user = findByIdentity(identity)
                .filter(candidate -> candidate.status() == UserStatus.ACTIVE)
                .filter(candidate -> encoder.matches(passkey, candidate.passkeyHash()))
                .orElseThrow(() -> new AuthException("Invalid mobile/email or passkey"));

        AppUser updatedUser = user.withLastLoginAt(OffsetDateTime.now());
        updateLastLogin(updatedUser);

        String token = createToken(updatedUser.id());

        return new LoginResponse(token, toProfile(updatedUser));
    }

    public UserProfile profileFromAuthorization(String authorization) {
        AppUser user = userFromAuthorization(authorization);
        return toProfile(user);
    }

    public UserProfile requireAdmin(String authorization) {
        AppUser user = userFromAuthorization(authorization);
        if (user.role() != UserRole.ADMIN) {
            throw new AuthorizationException("Admin access required");
        }
        return toProfile(user);
    }

    public java.util.List<UserProfile> listUsers() {
        return jdbcTemplate.query("SELECT * FROM app_users ORDER BY created_at DESC", userRowMapper)
                .stream()
                .map(this::toProfile)
                .toList();
    }

    public UserProfile createUser(String name, String email, String mobile, String alias, String passkey, UserRole role) {
        OffsetDateTime now = OffsetDateTime.now();
        UUID id = UUID.randomUUID();
        try {
            jdbcTemplate.update("""
                    INSERT INTO app_users (id, name, email, mobile, alias, passkey_hash, role, status, created_at, updated_at, last_login_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    id,
                    name.trim(),
                    email.trim(),
                    mobile.trim(),
                    normalize(alias),
                    encoder.encode(passkey),
                    role.name(),
                    UserStatus.ACTIVE.name(),
                    now,
                    now,
                    null
            );
        } catch (DuplicateKeyException exception) {
            throw new AuthException("User email, mobile, or alias already exists");
        }

        return findById(id).map(this::toProfile).orElseThrow(() -> new AuthException("Unable to create user"));
    }

    public UserProfile updateStatus(UUID userId, UserStatus status) {
        int updated = jdbcTemplate.update(
                "UPDATE app_users SET status = ?, updated_at = ? WHERE id = ?",
                status.name(),
                OffsetDateTime.now(),
                userId
        );
        if (updated == 0) {
            throw new AuthException("User not found");
        }
        return findById(userId).map(this::toProfile).orElseThrow(() -> new AuthException("User not found"));
    }

    public UserProfile resetPasskey(UUID userId, String passkey) {
        int updated = jdbcTemplate.update(
                "UPDATE app_users SET passkey_hash = ?, updated_at = ? WHERE id = ?",
                encoder.encode(passkey),
                OffsetDateTime.now(),
                userId
        );
        if (updated == 0) {
            throw new AuthException("User not found");
        }
        return findById(userId).map(this::toProfile).orElseThrow(() -> new AuthException("User not found"));
    }

    private AppUser userFromAuthorization(String authorization) {
        String token = authorization == null ? "" : authorization.replaceFirst("(?i)^Bearer\\s+", "").trim();
        UUID userId = userIdFromToken(token);
        AppUser user = findById(userId).orElseThrow(() -> new AuthException("Invalid or expired session"));
        if (user.status() != UserStatus.ACTIVE) {
            throw new AuthException("User is not active");
        }
        return user;
    }

    private Optional<AppUser> findByIdentity(String identity) {
        String normalized = normalize(identity);
        return jdbcTemplate.query("""
                SELECT * FROM app_users
                WHERE LOWER(email) = ? OR LOWER(mobile) = ? OR LOWER(alias) = ?
                """, userRowMapper, normalized, normalized, normalized).stream().findFirst();
    }

    private Optional<AppUser> findById(UUID userId) {
        return jdbcTemplate.query("SELECT * FROM app_users WHERE id = ?", userRowMapper, userId).stream().findFirst();
    }

    private void seedUser(String name, String email, String mobile, String passkey, UserRole role, String alias) {
        Integer existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE LOWER(email) = ? OR LOWER(mobile) = ? OR LOWER(alias) = ?",
                Integer.class,
                normalize(email),
                normalize(mobile),
                normalize(alias)
        );
        if (existing != null && existing > 0) {
            return;
        }
        OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update("""
                INSERT INTO app_users (id, name, email, mobile, alias, passkey_hash, role, status, created_at, updated_at, last_login_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                name,
                email,
                mobile,
                alias,
                encoder.encode(passkey),
                role.name(),
                UserStatus.ACTIVE.name(),
                now,
                now,
                null
        );
    }

    private void removeNonAdminLoginUsers() {
        jdbcTemplate.update("""
                DELETE FROM app_users
                WHERE LOWER(email) <> ? AND LOWER(COALESCE(alias, '')) <> ?
                """,
                normalize("admin@aiceo.local"),
                normalize("admin")
        );
    }

    private void updateLastLogin(AppUser user) {
        jdbcTemplate.update(
                "UPDATE app_users SET updated_at = ?, last_login_at = ? WHERE id = ?",
                user.updatedAt(),
                user.lastLoginAt(),
                user.id()
        );
    }

    private UserProfile toProfile(AppUser user) {
        return new UserProfile(
                user.id(),
                user.name(),
                user.email(),
                user.mobile(),
                user.role(),
                user.status(),
                user.lastLoginAt()
        );
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private String createToken(UUID userId) {
        String payload = "v1." + userId;
        return payload + "." + sign(payload);
    }

    private UUID userIdFromToken(String token) {
        String[] parts = token.split("\\.");
        if (parts.length != 3 || !parts[0].equals("v1")) {
            throw new AuthException("Invalid or expired session");
        }

        String payload = parts[0] + "." + parts[1];
        if (!constantTimeEquals(sign(payload), parts[2])) {
            throw new AuthException("Invalid or expired session");
        }

        try {
            return UUID.fromString(parts[1]);
        } catch (IllegalArgumentException exception) {
            throw new AuthException("Invalid or expired session");
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(tokenSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to sign auth token", exception);
        }
    }

    private boolean constantTimeEquals(String expected, String actual) {
        try {
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    actual.getBytes(StandardCharsets.UTF_8)
            );
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to compare auth token", exception);
        }
    }
}
