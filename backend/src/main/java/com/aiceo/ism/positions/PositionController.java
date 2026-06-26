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

    public PositionController(PositionMonitoringService positionMonitoringService) {
        this.positionMonitoringService = positionMonitoringService;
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

    @PostMapping("/review-due")
    Map<String, Object> reviewDue() {
        int updated = positionMonitoringService.reviewAllOpenNow();
        return Map.of("status", "success", "updated", updated, "mode", "manual-force-review");
    }
}
