package com.aiceo.ism.positions;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record OpenPositionRequest(
        String scanId,
        @NotBlank String symbol,
        @NotBlank String companyName,
        @NotBlank String sector,
        String exchange,
        @NotBlank String side,
        @Positive Double entryPrice,
        @Positive Double target1,
        @Positive Double target2,
        @Positive Double stopLoss,
        @Min(1) Integer quantity,
        @NotBlank String originAction,
        @Min(0) int originRank,
        @Min(0) int originConfidence
) {
    public OpenPositionRequest {
        exchange = exchange == null || exchange.isBlank() ? "NSE" : exchange.trim().toUpperCase();
    }

    public int quantityOrDefault() {
        return quantity == null || quantity < 1 ? 1 : quantity;
    }

    public String scanIdOrNull() {
        return scanId == null || scanId.isBlank() ? null : scanId.trim();
    }

    public double requiredEntryPrice() {
        if (entryPrice == null || entryPrice <= 0) {
            throw new IllegalArgumentException("Entry price is required when live quote cannot be used.");
        }
        return entryPrice;
    }

    public double target1OrDefault() {
        return target1OrDefault(requiredEntryPrice());
    }

    public double target1OrDefault(double resolvedEntryPrice) {
        if (target1 != null && target1 > 0) {
            return target1;
        }
        return "SELL".equalsIgnoreCase(side) ? resolvedEntryPrice * 0.99 : resolvedEntryPrice * 1.01;
    }

    public double target2OrDefault() {
        return target2OrDefault(requiredEntryPrice());
    }

    public double target2OrDefault(double resolvedEntryPrice) {
        if (target2 != null && target2 > 0) {
            return target2;
        }
        return "SELL".equalsIgnoreCase(side) ? resolvedEntryPrice * 0.98 : resolvedEntryPrice * 1.02;
    }

    public double stopLossOrDefault() {
        return stopLossOrDefault(requiredEntryPrice());
    }

    public double stopLossOrDefault(double resolvedEntryPrice) {
        if (stopLoss != null && stopLoss > 0) {
            return stopLoss;
        }
        return "SELL".equalsIgnoreCase(side) ? resolvedEntryPrice * 1.01 : resolvedEntryPrice * 0.99;
    }
}
