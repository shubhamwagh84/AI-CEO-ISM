package com.aiceo.ism.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.TechnicalSignalCalculator;
import com.aiceo.ism.stocks.Stock;

class IntradayDecisionServiceTest {
    private final IntradayDecisionService service = new IntradayDecisionService(1.0, 0.25, 3.0, 2.0, 0.4, 3.0);

    private Candidate candidate() {
        return new Candidate(new Stock("TEST", "Test Ltd", "IT"), CandidateSource.SCAN_UNIVERSE, "scan universe");
    }

    private MarketContext marketContext(String preferredSide) {
        return new MarketContext(
                "Neutral", "Medium", preferredSide, 0, 0, 0, "", 0, 0, 0,
                List.of(), List.of(), "live", OffsetDateTime.now());
    }

    private IntradaySnapshot bullishSnapshot(double atr) {
        return new IntradaySnapshot(
                "TEST", 1000, 998, 1010, 995, 990, 800_000, 300_000, 2.5,
                995, 998, 990, 60, atr, 0, 0);
    }

    private IntradaySnapshot bearishSnapshot(double atr) {
        return new IntradaySnapshot(
                "TEST", 1000, 1002, 1005, 995, 1010, 800_000, 300_000, 2.5,
                1005, 998, 1005, 40, atr, 0, 0);
    }

    @Test
    void target1RiskRewardIsAtLeastTwoToOneForBuy() {
        IntradayDecision decision = service.decide(candidate(), bullishSnapshot(8), marketContext("Buy"));

        assertThat(decision.action()).isEqualTo("BUY");
        assertThat(decision.riskRewardRatio()).isGreaterThanOrEqualTo(1.99);
    }

    @Test
    void target1RiskRewardIsAtLeastTwoToOneForSell() {
        IntradayDecision decision = service.decide(candidate(), bearishSnapshot(8), marketContext("Sell"));

        assertThat(decision.action()).isEqualTo("SELL");
        assertThat(decision.riskRewardRatio()).isGreaterThanOrEqualTo(1.99);
    }

    @Test
    void stopDistanceIsFlooredForIlliquidStock() {
        IntradayDecision decision = service.decide(candidate(), bullishSnapshot(0.01), marketContext("Buy"));

        double stopDistancePercent = (1000 - decision.stopLoss()) / 1000 * 100;
        assertThat(stopDistancePercent).isCloseTo(0.4, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    void stopDistanceIsCappedForVolatileStock() {
        IntradayDecision decision = service.decide(candidate(), bullishSnapshot(100), marketContext("Buy"));

        double stopDistancePercent = (1000 - decision.stopLoss()) / 1000 * 100;
        assertThat(stopDistancePercent).isCloseTo(3.0, org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    void technicalScoreMatchesWhatAgentWouldReportForSameAction() {
        IntradaySnapshot snapshot = bullishSnapshot(8);
        IntradayDecision decision = service.decide(candidate(), snapshot, marketContext("Buy"));

        int agentScore = TechnicalSignalCalculator.evaluate(decision.action(), snapshot).score();

        assertThat(decision.technicalScore()).isEqualTo(agentScore);
    }

    @Test
    void entryTargetStopVaryByStockUnlikeOldFixedPercentages() {
        IntradayDecision lowVolatility = service.decide(candidate(), bullishSnapshot(4), marketContext("Buy"));
        IntradayDecision highVolatility = service.decide(candidate(), bullishSnapshot(12), marketContext("Buy"));

        assertThat(lowVolatility.stopLoss()).isNotEqualTo(highVolatility.stopLoss());
        assertThat(lowVolatility.target1()).isNotEqualTo(highVolatility.target1());
    }
}
