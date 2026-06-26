package com.aiceo.ism.backtest;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/backtests")
public class BacktestController {
    private final BacktestTrackerService backtestTrackerService;

    public BacktestController(BacktestTrackerService backtestTrackerService) {
        this.backtestTrackerService = backtestTrackerService;
    }

    @GetMapping
    List<OpportunityBacktestItem> latest(@RequestParam(name = "limit", defaultValue = "50") int limit) {
        return backtestTrackerService.latest(limit);
    }

    @GetMapping("/scan/{scanId}")
    List<OpportunityBacktestItem> forScan(@PathVariable("scanId") String scanId) {
        return backtestTrackerService.forScan(scanId);
    }

    @PostMapping("/update-due")
    BacktestUpdateResponse updateDue() {
        return new BacktestUpdateResponse(backtestTrackerService.updateDueCheckpointsNow());
    }

    record BacktestUpdateResponse(int updatedRows) {
    }
}
