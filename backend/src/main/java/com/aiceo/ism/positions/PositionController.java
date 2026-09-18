package com.aiceo.ism.positions;

import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/positions")
public class PositionController {
    private final PositionMonitoringService positionMonitoringService;
    private final BestStocksTodayService bestStocksTodayService;

    public PositionController(PositionMonitoringService positionMonitoringService, BestStocksTodayService bestStocksTodayService) {
        this.positionMonitoringService = positionMonitoringService;
        this.bestStocksTodayService = bestStocksTodayService;
    }

    @GetMapping
    List<OpenPositionItem> list(@RequestParam(name = "status", required = false) String status) {
        return positionMonitoringService.list(status);
    }

    @PostMapping("/open")
    OpenPositionItem open(@Valid @RequestBody OpenPositionRequest request) {
        return positionMonitoringService.open(request);
    }

    @PostMapping("/{positionId}/close")
    OpenPositionItem close(@PathVariable("positionId") long positionId) {
        try {
            return positionMonitoringService.close(positionId);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/{positionId}/chart")
    PositionChartResponse chart(@PathVariable("positionId") long positionId) {
        try {
            return positionMonitoringService.chart(positionId);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @GetMapping("/{positionId}/daily-volume-profile")
    PositionDailyVolumeProfile dailyVolumeProfile(@PathVariable("positionId") long positionId) {
        try {
            return positionMonitoringService.dailyVolumeProfile(positionId);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @PostMapping("/review-due")
    Map<String, Object> reviewDue() {
        int updated = positionMonitoringService.reviewAllOpenNow();
        return Map.of("status", "success", "updated", updated, "mode", "manual-force-review");
    }

    @GetMapping("/best-stocks-today")
    BestStocksTodayResponse bestStocksToday() {
        return bestStocksTodayService.history();
    }
}
