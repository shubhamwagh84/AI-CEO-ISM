package com.aiceo.ism.auth;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AppUser(
        UUID id,
        String name,
        String email,
        String mobile,
        String passkeyHash,
        UserRole role,
        UserStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime lastLoginAt
) {
    public AppUser withLastLoginAt(OffsetDateTime lastLoginAt) {
        return new AppUser(id, name, email, mobile, passkeyHash, role, status, createdAt, OffsetDateTime.now(), lastLoginAt);
    }
}
