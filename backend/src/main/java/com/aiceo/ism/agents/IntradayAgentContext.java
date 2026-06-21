package com.aiceo.ism.agents;

import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;

public record IntradayAgentContext(
        MarketContext marketContext,
        IntradaySnapshot snapshot,
        int candidateIndex,
        String action,
        int technicalScore,
        int volumeScore,
        int riskScore,
        String qaStatus,
        String marketSourceStatus,
        String snapshotSourceStatus
) {
}
