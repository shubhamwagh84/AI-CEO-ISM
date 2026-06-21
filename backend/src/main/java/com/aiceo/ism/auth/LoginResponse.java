package com.aiceo.ism.auth;

public record LoginResponse(
        String token,
        UserProfile user
) {
}
