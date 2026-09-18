package com.aiceo.ism.marketmovers;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/market-movers")
public class MarketMoversController {
    private final MarketMoversService marketMoversService;

    public MarketMoversController(MarketMoversService marketMoversService) {
        this.marketMoversService = marketMoversService;
    }

    @GetMapping
    MarketMoversResponse all(@RequestParam(name = "refresh", defaultValue = "false") boolean refresh) {
        return marketMoversService.all(refresh);
    }

    @GetMapping("/{category:top-gainers|top-losers}")
    MarketMoverCategoryResult category(
            @PathVariable("category") String category,
            @RequestParam(name = "refresh", defaultValue = "false") boolean refresh
    ) {
        return marketMoversService.category(category, refresh);
    }

    @GetMapping("/{category:top-gainers|top-losers}/rank-history")
    MarketMoverRankHistoryResponse rankHistory(
            @PathVariable("category") String category,
            @RequestParam("symbol") String symbol
    ) {
        return marketMoversService.rankHistory(category, symbol);
    }

    @GetMapping("/persistent")
    PersistentMoversResponse persistentMovers(
            @RequestParam(name = "windowMinutes", required = false) Integer windowMinutes
    ) {
        return marketMoversService.persistentMovers(windowMinutes);
    }
}
