package com.aiceo.ism.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class CeoRankingServiceTest {
    @Test
    void ranksByConfidenceDescendingAndHonorsRequestedLimit() {
        List<StockOpportunity> ranked = new CeoRankingService().rank(List.of(
                opportunity("LOW", 55), opportunity("TOP", 91), opportunity("MID", 72)), 2);

        assertThat(ranked).extracting(StockOpportunity::symbol).containsExactly("TOP", "MID");
        assertThat(ranked).extracting(StockOpportunity::rank).containsExactly(1, 2);
    }

    private StockOpportunity opportunity(String symbol, int confidence) {
        return new StockOpportunity(0, symbol, symbol, "IT", "NSE", "BUY", 100, 100, 102, 104, 98, 2,
                "Small", "Medium", confidence, "reason", "Approved", "live", List.of(), List.of(),
                OffsetDateTime.now(), List.of());
    }
}
