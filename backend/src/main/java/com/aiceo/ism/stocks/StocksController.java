package com.aiceo.ism.stocks;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.scan.ScanResult;
import com.aiceo.ism.scan.ScanService;
import com.aiceo.ism.scan.StockOpportunity;

@RestController
@RequestMapping("/api/stocks")
public class StocksController {
    private final StocksService stocksService;
    private final ScanService scanService;
    private final StockHistoryService stockHistoryService;
    private final StockCandleService stockCandleService;

    public StocksController(
            StocksService stocksService,
            ScanService scanService,
            StockHistoryService stockHistoryService,
            StockCandleService stockCandleService
    ) {
        this.stocksService = stocksService;
        this.scanService = scanService;
        this.stockHistoryService = stockHistoryService;
        this.stockCandleService = stockCandleService;
    }

    @GetMapping("/list")
    List<Stock> list() {
        return stocksService.listStocks();
    }

    @GetMapping("/search")
    List<Stock> search(
            @RequestParam("q") String query,
            @RequestParam(name = "limit", defaultValue = "12") int limit
    ) {
        return stocksService.searchStocks(query, limit);
    }

    @GetMapping("/history/summary")
    List<StockHistorySummaryItem> historySummary() {
        return stockHistoryService.summary();
    }

    @GetMapping("/{symbol}/analysis")
    StockOpportunity analysis(@PathVariable("symbol") String symbol) {
        ScanResult result = scanService.latestResult();
        return result.opportunities().stream()
                .filter(stock -> stock.symbol().equalsIgnoreCase(symbol))
                .findFirst()
                .orElseThrow();
    }

    @GetMapping("/{symbol}/candles")
    StockCandlesResponse candles(
            @PathVariable("symbol") String symbol,
            @RequestParam(defaultValue = "NSE") String exchange,
            @RequestParam(defaultValue = "5m") String interval
    ) {
        return stockCandleService.candles(symbol, exchange, interval);
    }

    @GetMapping("/{symbol}/history")
    StockHistoryResult history(@PathVariable("symbol") String symbol) {
        return stockHistoryService.history(symbol);
    }
}
