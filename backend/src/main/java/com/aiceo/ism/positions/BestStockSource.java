package com.aiceo.ism.positions;

public record BestStockSource(
        String code,
        String label,
        int points,
        Integer rank,
        String detail
) {
}
