package com.aiceo.ism.market;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;
import com.aiceo.ism.stocks.StockCandlesResponse;

@RestController
@RequestMapping("/api/providers/market-data")
public class MarketDataProviderStatusController {
    private final MarketDataProviderStatusService statusService;
    private final MarketDataProvider marketDataProvider;
    private final ZerodhaQuoteService zerodhaQuoteService;
    private final ZerodhaHistoricalCandleService zerodhaHistoricalCandleService;
    private final ZerodhaInstrumentSyncService zerodhaInstrumentSyncService;
    private final BrokerSessionRepository brokerSessionRepository;
    private final AuthService authService;

    public MarketDataProviderStatusController(
            MarketDataProviderStatusService statusService,
            MarketDataProvider marketDataProvider,
            ZerodhaQuoteService zerodhaQuoteService,
            ZerodhaHistoricalCandleService zerodhaHistoricalCandleService,
            ZerodhaInstrumentSyncService zerodhaInstrumentSyncService,
            BrokerSessionRepository brokerSessionRepository,
            AuthService authService
    ) {
        this.statusService = statusService;
        this.marketDataProvider = marketDataProvider;
        this.zerodhaQuoteService = zerodhaQuoteService;
        this.zerodhaHistoricalCandleService = zerodhaHistoricalCandleService;
        this.zerodhaInstrumentSyncService = zerodhaInstrumentSyncService;
        this.brokerSessionRepository = brokerSessionRepository;
        this.authService = authService;
    }

    @GetMapping("/status")
    MarketDataProviderStatus status() {
        return statusService.status();
    }

    @GetMapping("/snapshot")
    IntradaySnapshot snapshot(@RequestParam(name = "symbol", defaultValue = "RELIANCE") String symbol) {
        return marketDataProvider.intradaySnapshot(symbol);
    }

    @GetMapping("/zerodha/quote")
    ZerodhaQuoteResponse zerodhaQuote(
            @RequestParam(name = "symbol", defaultValue = "RELIANCE") String symbol,
            @RequestParam(name = "exchange", defaultValue = "NSE") String exchange
    ) {
        return zerodhaQuoteService.quote(symbol, exchange);
    }

    @GetMapping("/zerodha/candles")
    StockCandlesResponse zerodhaCandles(
            @RequestParam(name = "symbol", defaultValue = "RELIANCE") String symbol,
            @RequestParam(name = "exchange", defaultValue = "NSE") String exchange,
            @RequestParam(name = "interval", defaultValue = "5m") String interval
    ) {
        return zerodhaHistoricalCandleService.candles(symbol, exchange, interval);
    }

    @GetMapping("/zerodha/instruments/status")
    ZerodhaInstrumentSyncResponse zerodhaInstrumentStatus(
            @RequestParam(name = "exchange", defaultValue = "NSE") String exchange
    ) {
        return zerodhaInstrumentSyncService.status(exchange);
    }

    @GetMapping("/zerodha/instruments/sync")
    ZerodhaInstrumentSyncResponse syncZerodhaInstruments(
            @RequestParam(name = "exchange", defaultValue = "NSE") String exchange
    ) {
        return zerodhaInstrumentSyncService.sync(exchange);
    }

    @DeleteMapping("/zerodha/session")
    MarketDataProviderStatus clearZerodhaSession(@RequestHeader("Authorization") String authorization) {
        authService.requireAdmin(authorization);
        brokerSessionRepository.delete("zerodha");
        return statusService.status();
    }
}
