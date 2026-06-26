package com.aiceo.ism.scan;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.aiceo.ism.auth.AuthService;

@RestController
@RequestMapping("/api/scan")
public class ScanController {
    private final ScanService scanService;
    private final ScanJobService scanJobService;
    private final AuthService authService;

    public ScanController(ScanService scanService, ScanJobService scanJobService, AuthService authService) {
        this.scanService = scanService;
        this.scanJobService = scanJobService;
        this.authService = authService;
    }

    @PostMapping("/intraday")
    ScanResult runIntraday(@Valid @RequestBody(required = false) ScanRequest request) {
        return scanService.runIntradayScan(request == null ? new ScanRequest(null, null) : request);
    }

    @PostMapping("/intraday/jobs")
    ScanJobStatus startIntradayJob(@Valid @RequestBody(required = false) ScanRequest request) {
        return scanJobService.startIntradayScan(request == null ? new ScanRequest(null, null) : request);
    }

    @GetMapping("/jobs/active")
    ScanJobStatus activeScanJob() {
        return scanJobService.activeJob()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No active scan job"));
    }

    @GetMapping("/jobs/{jobId}")
    ScanJobStatus scanJob(@PathVariable("jobId") String jobId) {
        return scanJobService.find(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Scan job not found"));
    }

    @GetMapping("/results")
    ScanResult results() {
        return scanService.latestResult();
    }

    @GetMapping("/history")
    List<ScanHistoryItem> history() {
        return scanService.history();
    }

    @GetMapping("/history/{scanId}")
    ScanResult historyResult(@PathVariable("scanId") String scanId) {
        try {
            return scanService.historyResult(scanId);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, exception.getMessage(), exception);
        }
    }

    @DeleteMapping("/history/{scanId}")
    void deleteHistoryResult(@RequestHeader("Authorization") String authorization, @PathVariable("scanId") String scanId) {
        authService.requireAdmin(authorization);
        scanService.deleteHistoryResult(scanId);
    }
}
