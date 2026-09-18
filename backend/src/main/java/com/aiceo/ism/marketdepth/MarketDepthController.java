package com.aiceo.ism.marketdepth;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/market-depth")
public class MarketDepthController {
    private final MarketDepthService marketDepthService;

    public MarketDepthController(MarketDepthService marketDepthService) {
        this.marketDepthService = marketDepthService;
    }

    @GetMapping
    MarketDepthResponse current() {
        return marketDepthService.current();
    }

    @PostMapping("/subscription")
    MarketDepthResponse subscribe(@Valid @RequestBody MarketDepthSubscribeRequest request) {
        return marketDepthService.subscribe(request.symbol());
    }

    @DeleteMapping("/subscription")
    MarketDepthResponse disconnect() {
        return marketDepthService.disconnect();
    }
}
