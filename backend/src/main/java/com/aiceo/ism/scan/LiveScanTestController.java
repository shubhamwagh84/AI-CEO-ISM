package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;

@RestController
@RequestMapping("/api/scan/live-test")
public class LiveScanTestController {
    private static final int MAX_TEST_RUNS = 4;
    private static final int MAX_TEST_LIMIT = 500;

    private final AuthService authService;
    private final ScanService scanService;

    public LiveScanTestController(AuthService authService, ScanService scanService) {
        this.authService = authService;
        this.scanService = scanService;
    }

    @PostMapping
    LiveScanTestResponse run(
            @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody(required = false) LiveScanTestRequest request
    ) {
        authService.requireAdmin(authorization);
        List<Integer> limits = normalizeLimits(request == null ? List.of() : request.limits());
        OffsetDateTime startedAt = OffsetDateTime.now();
        List<LiveScanTestRun> runs = new ArrayList<>();

        for (Integer limit : limits) {
            long start = System.currentTimeMillis();
            try {
                ScanResult result = scanService.runIntradayScan(new ScanRequest(
                        "CEO, live test top " + limit + " intraday opportunities today",
                        limit
                ));
                runs.add(new LiveScanTestRun(
                        limit,
                        "completed",
                        result.scanId(),
                        result.opportunities().size(),
                        result.stocksScanned(),
                        System.currentTimeMillis() - start,
                        null
                ));
            } catch (RuntimeException exception) {
                runs.add(new LiveScanTestRun(
                        limit,
                        "failed",
                        null,
                        0,
                        0,
                        System.currentTimeMillis() - start,
                        exception.getMessage()
                ));
            }
        }

        long completed = runs.stream().filter(run -> "completed".equalsIgnoreCase(run.status())).count();
        return new LiveScanTestResponse(
                completed == runs.size() ? "completed" : completed == 0 ? "failed" : "partial",
                startedAt,
                OffsetDateTime.now(),
                runs
        );
    }

    private List<Integer> normalizeLimits(List<Integer> requestedLimits) {
        List<Integer> source = requestedLimits == null || requestedLimits.isEmpty()
                ? List.of(5)
                : requestedLimits;
        return source.stream()
                .filter(limit -> limit != null && limit > 0)
                .map(limit -> Math.min(limit, MAX_TEST_LIMIT))
                .distinct()
                .limit(MAX_TEST_RUNS)
                .toList();
    }

    record LiveScanTestRequest(List<Integer> limits) {
    }

    record LiveScanTestResponse(
            String status,
            OffsetDateTime startedAt,
            OffsetDateTime completedAt,
            List<LiveScanTestRun> runs
    ) {
    }

    record LiveScanTestRun(
            int limit,
            String status,
            String scanId,
            int resultCount,
            int stocksScanned,
            long durationMs,
            String error
    ) {
    }
}
