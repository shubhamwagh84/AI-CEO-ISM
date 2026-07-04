package com.aiceo.ism.signals;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

@Service
public class OptionsDataSignalService {
    private final OptionsDataProvider provider;

    public OptionsDataSignalService(OptionsDataProvider provider) {
        this.provider = provider;
    }

    public OptionsSignal signal(String symbol, String action, double currentPrice) {
        OptionsData data = provider.data(symbol, currentPrice);
        if (!data.fnoApplicable()) {
            return new OptionsSignal("Not F&O", 5, "not-applicable",
                    "The stock is not in the configured F&O universe, so options evidence is not applicable.",
                    List.of("Symbol reviewed: " + symbol), data.warnings());
        }
        if (!data.hasEvidence()) {
            return new OptionsSignal("Unavailable", 5, "unavailable",
                    "Verified option-chain values are unavailable, so options evidence does not change confidence.",
                    List.of("Required: PCR, writing strikes, max pain, or OI change"), data.warnings());
        }

        int bullish = 0;
        int bearish = 0;
        if (data.putCallRatio() != null) {
            if (data.putCallRatio() >= 1.1) bullish++;
            if (data.putCallRatio() <= 0.8) bearish++;
        }
        if (positive(data.putOiChangePercent())) bullish++;
        if (positive(data.callOiChangePercent())) bearish++;
        if (data.supportStrike() != null && currentPrice >= data.supportStrike()) bullish++;
        if (data.resistanceStrike() != null && currentPrice <= data.resistanceStrike()) bearish++;
        if (data.putWritingStrike() != null && currentPrice >= data.putWritingStrike()) bullish++;
        if (data.callWritingStrike() != null && currentPrice <= data.callWritingStrike()) bearish++;

        String signal = bullish > bearish ? "Bullish Options Support" : bearish > bullish ? "Bearish Options Resistance" : "Options Neutral";
        int directional = bullish - bearish;
        int score = Math.max(0, Math.min(10, 5 + directional));
        List<String> warnings = new ArrayList<>(data.warnings());
        if (conflicts(action, signal)) warnings.add("Options direction conflicts with the proposed " + action + " action.");
        if (data.unusualActivity()) warnings.add("Unusual options activity is present; verify liquidity and event risk.");
        return new OptionsSignal(signal, score, data.sourceStatus(),
                signal + " based only on verified PCR, writing, strike, and OI evidence.", data.evidence(), warnings);
    }

    private boolean positive(Double value) { return value != null && value >= 5; }
    private boolean conflicts(String action, String signal) {
        return ("BUY".equalsIgnoreCase(action) && signal.startsWith("Bearish"))
                || ("SELL".equalsIgnoreCase(action) && signal.startsWith("Bullish"));
    }

    public record OptionsSignal(String signal, int score, String sourceStatus, String summary,
                                List<String> evidence, List<String> warnings) { }
}
