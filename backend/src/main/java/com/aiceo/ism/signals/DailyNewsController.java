package com.aiceo.ism.signals;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/daily-news")
public class DailyNewsController {
    private final DailyNewsService dailyNewsService;
    private final DailyNewsAiAnalysisService dailyNewsAiAnalysisService;

    public DailyNewsController(DailyNewsService dailyNewsService, DailyNewsAiAnalysisService dailyNewsAiAnalysisService) {
        this.dailyNewsService = dailyNewsService;
        this.dailyNewsAiAnalysisService = dailyNewsAiAnalysisService;
    }

    @GetMapping
    DailyNewsResponse latest(@RequestParam(name = "refresh", defaultValue = "false") boolean refresh) {
        return dailyNewsService.latest(refresh);
    }

    @GetMapping("/{pulseId}/analysis")
    DailyNewsAiAnalysis analysis(@PathVariable String pulseId) {
        return dailyNewsAiAnalysisService.get(pulseId);
    }

    @PostMapping("/{pulseId}/analysis")
    DailyNewsAiAnalysis analyze(
            @PathVariable String pulseId,
            @RequestParam(name = "force", defaultValue = "false") boolean force
    ) {
        return dailyNewsAiAnalysisService.analyze(pulseId, force);
    }

    @PostMapping("/{pulseId}/reject")
    DailyNewsAiAnalysis reject(@PathVariable String pulseId) {
        return dailyNewsAiAnalysisService.reject(pulseId);
    }
}
