package com.aiceo.ism.marketmovers;

import java.util.List;

public record PersistentMoverCategoryResult(
        String category,
        String label,
        int totalTracked,
        int qualifiedCount,
        List<PersistentMoverItem> items
) {
}
