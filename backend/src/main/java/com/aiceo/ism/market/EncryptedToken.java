package com.aiceo.ism.market;

public record EncryptedToken(
        String encryptedValue,
        String nonce
) {
}
