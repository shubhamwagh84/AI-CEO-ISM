package com.aiceo.ism.signals;

import java.util.List;

public record TrendingNewsSourceGroup(
        String code,
        String label,
        String summary,
        int count,
        List<String> symbols
) {
}
