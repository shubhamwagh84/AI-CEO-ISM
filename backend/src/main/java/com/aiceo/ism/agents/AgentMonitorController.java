package com.aiceo.ism.agents;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/agents")
public class AgentMonitorController {
    private final AgentMonitorService agentMonitorService;

    public AgentMonitorController(AgentMonitorService agentMonitorService) {
        this.agentMonitorService = agentMonitorService;
    }

    @GetMapping("/summary")
    List<AgentMonitorItem> summary() {
        return agentMonitorService.summary();
    }
}
