package com.aiceo.ism.auth;

import java.time.OffsetDateTime;
import java.util.UUID;

public record UserProfile(
        UUID id,
        String name,
        String email,
        String mobile,
        UserRole role,
        UserStatus status,
        OffsetDateTime lastLoginAt
) {
}
