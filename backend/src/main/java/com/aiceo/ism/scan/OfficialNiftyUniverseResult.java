package com.aiceo.ism.scan;

import java.util.List;

import com.aiceo.ism.stocks.Stock;

public record OfficialNiftyUniverseResult(
        List<Stock> stocks,
        String indexName,
        String sourceUrl,
        int requestedLimit,
        int fetchedCount,
        int mappedCount,
        List<String> unmappedSymbols,
        boolean officialSourceUsed,
        String summary
) {
}
