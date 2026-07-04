package com.aiceo.ism.stocks;

import java.util.List;

import org.springframework.stereotype.Service;

import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.ZerodhaInstrumentRepository;
import com.aiceo.ism.market.ZerodhaInstrumentSyncResponse;
import com.aiceo.ism.market.ZerodhaInstrumentSyncService;

@Service
public class StocksService {
    private final MarketDataProvider marketDataProvider;
    private final ZerodhaInstrumentRepository instrumentRepository;
    private final ZerodhaInstrumentSyncService instrumentSyncService;

    public StocksService(
            MarketDataProvider marketDataProvider,
            ZerodhaInstrumentRepository instrumentRepository,
            ZerodhaInstrumentSyncService instrumentSyncService
    ) {
        this.marketDataProvider = marketDataProvider;
        this.instrumentRepository = instrumentRepository;
        this.instrumentSyncService = instrumentSyncService;
    }

    public List<Stock> listStocks() {
        return marketDataProvider.listStocks();
    }

    public List<Stock> listStocks(int limit) {
        return marketDataProvider.listStocks(limit);
    }

    public List<Stock> searchStocks(String query, int limit) {
        List<Stock> matches = instrumentRepository.searchEquityStocks(query, limit);
        if (!matches.isEmpty() || instrumentRepository.count("NSE") + instrumentRepository.count("BSE") > 0) {
            return matches;
        }

        ZerodhaInstrumentSyncResponse nse = instrumentSyncService.sync("NSE");
        ZerodhaInstrumentSyncResponse bse = instrumentSyncService.sync("BSE");
        matches = instrumentRepository.searchEquityStocks(query, limit);
        if (!matches.isEmpty()) {
            return matches;
        }
        if (!"success".equalsIgnoreCase(nse.status()) && !"success".equalsIgnoreCase(bse.status())) {
            throw new IllegalStateException("Zerodha instruments are not synced yet. NSE: "
                    + nse.message() + " BSE: " + bse.message());
        }
        return matches;
    }

    public List<Stock> findStocksBySymbols(List<String> symbols) {
        List<Stock> matches = instrumentRepository.findEquityStocksBySymbols(symbols);
        if (!matches.isEmpty() || instrumentRepository.count("NSE") + instrumentRepository.count("BSE") > 0) {
            return matches;
        }

        ZerodhaInstrumentSyncResponse nse = instrumentSyncService.sync("NSE");
        ZerodhaInstrumentSyncResponse bse = instrumentSyncService.sync("BSE");
        matches = instrumentRepository.findEquityStocksBySymbols(symbols);
        if (!matches.isEmpty()) {
            return matches;
        }
        if (!"success".equalsIgnoreCase(nse.status()) && !"success".equalsIgnoreCase(bse.status())) {
            throw new IllegalStateException("Zerodha instruments are not synced yet. NSE: "
                    + nse.message() + " BSE: " + bse.message());
        }
        return matches;
    }
}
