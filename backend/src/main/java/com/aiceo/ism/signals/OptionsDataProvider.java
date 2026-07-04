package com.aiceo.ism.signals;

public interface OptionsDataProvider {
    OptionsData data(String symbol);

    default OptionsData data(String symbol, double currentPrice) {
        return data(symbol);
    }
}
