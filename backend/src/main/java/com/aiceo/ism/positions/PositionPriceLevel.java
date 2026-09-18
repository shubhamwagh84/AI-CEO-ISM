package com.aiceo.ism.positions;

public record PositionPriceLevel(
        String label,
        double price,
        int touches
) {
}
