package com.aiceo.ism.positions;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record OpenPositionRequest(
        @NotBlank String scanId,
        @NotBlank String symbol,
        @NotBlank String companyName,
        @NotBlank String sector,
        String exchange,
        @NotBlank String side,
        @NotNull @Positive double entryPrice,
        @NotNull @Positive double target1,
        @NotNull @Positive double target2,
        @NotNull @Positive double stopLoss,
        @Min(1) Integer quantity,
        @NotBlank String originAction,
        @Min(1) int originRank,
        @Min(0) int originConfidence
) {
    public OpenPositionRequest {
        exchange = exchange == null || exchange.isBlank() ? "NSE" : exchange.trim().toUpperCase();
    }

    public int quantityOrDefault() {
        return quantity == null || quantity < 1 ? 1 : quantity;
    }
}
