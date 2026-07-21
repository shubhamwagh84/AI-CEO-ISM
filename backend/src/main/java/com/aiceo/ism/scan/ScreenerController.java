package com.aiceo.ism.scan;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/screener")
public class ScreenerController {
    private final ScreenerService screenerService;
    private final ScreenerJobService screenerJobService;

    public ScreenerController(ScreenerService screenerService, ScreenerJobService screenerJobService) {
        this.screenerService = screenerService;
        this.screenerJobService = screenerJobService;
    }

    @PostMapping("/find")
    public ScreenerResult find(@RequestBody(required = false) ScanRequest request) {
        return screenerService.find(request);
    }

    @PostMapping("/find/jobs")
    public ScreenerJobStatus startFindJob(@RequestBody(required = false) ScanRequest request) {
        return screenerJobService.start(request);
    }

    @GetMapping("/jobs/active")
    public ScreenerJobStatus activeJob() {
        return screenerJobService.active()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No active Stock Finder job"));
    }

    @GetMapping("/jobs/{jobId}")
    public ScreenerJobStatus findJob(@PathVariable("jobId") String jobId) {
        return screenerJobService.find(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Stock Finder job not found"));
    }
}
