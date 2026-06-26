package com.aiceo.ism.ai;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/runs")
public class AiAgentRunController {
    private final AiAgentRunRepository repository;

    public AiAgentRunController(AiAgentRunRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/recent")
    List<AiAgentRun> recent(@RequestParam(defaultValue = "20") int limit) {
        return repository.recent(limit);
    }

    @GetMapping("/scan/{scanId}")
    List<AiAgentRun> byScan(@PathVariable("scanId") String scanId) {
        return repository.byScan(scanId);
    }

    @GetMapping("/symbol/{symbol}")
    List<AiAgentRun> bySymbol(@PathVariable("symbol") String symbol) {
        return repository.bySymbol(symbol);
    }
}
