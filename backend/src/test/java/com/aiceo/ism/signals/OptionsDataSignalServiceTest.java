package com.aiceo.ism.signals;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

class OptionsDataSignalServiceTest {
    @Test
    void producesBullishSupportFromVerifiedPutWritingAndPcr() {
        OptionsDataProvider provider = symbol -> new OptionsData(symbol, true, "live-external",
                1.25, 3000.0, 3100.0, 3000.0, 3000.0, 3100.0,
                3.0, 12.0, false, List.of("Verified option chain"), List.of(), OffsetDateTime.now());

        OptionsDataSignalService.OptionsSignal signal = new OptionsDataSignalService(provider)
                .signal("RELIANCE", "BUY", 3025.0);

        assertThat(signal.signal()).isEqualTo("Bullish Options Support");
        assertThat(signal.score()).isGreaterThan(5);
        assertThat(signal.sourceStatus()).isEqualTo("live-external");
    }

    @Test
    void keepsMissingEvidenceUnavailableWithoutGuessing() {
        OptionsDataProvider provider = symbol -> new OptionsData(symbol, true, "unavailable",
                null, null, null, null, null, null, null, null, false,
                List.of(), List.of("No source"), OffsetDateTime.now());

        OptionsDataSignalService.OptionsSignal signal = new OptionsDataSignalService(provider)
                .signal("TCS", "BUY", 4000.0);

        assertThat(signal.signal()).isEqualTo("Unavailable");
        assertThat(signal.score()).isEqualTo(5);
    }
}
