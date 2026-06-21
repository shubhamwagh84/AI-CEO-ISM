package com.aiceo.ism.ceo;

import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.scan.ScanResult;
import com.aiceo.ism.scan.ScanRequest;
import com.aiceo.ism.scan.ScanService;
import com.aiceo.ism.scan.CeoCommandInterpreter;
import com.aiceo.ism.scan.ScanCommandIntent;

@RestController
@RequestMapping("/api/ceo")
public class CeoController {
    private final ScanService scanService;
    private final CeoCommandInterpreter ceoCommandInterpreter;

    public CeoController(ScanService scanService, CeoCommandInterpreter ceoCommandInterpreter) {
        this.scanService = scanService;
        this.ceoCommandInterpreter = ceoCommandInterpreter;
    }

    @PostMapping("/ask")
    Map<String, Object> ask(@Valid @RequestBody AskRequest request) {
        ScanRequest scanRequest = new ScanRequest(request.message(), request.limit());
        ScanCommandIntent intent = ceoCommandInterpreter.interpret(scanRequest);
        ScanResult result = scanService.runIntradayScan(intent);
        return Map.of(
                "question", request.message(),
                "answer", (intent.aiEnhanced() ? "CEO AI Agent" : "CEO deterministic parser")
                        + " interpreted this as a " + intent.scanType()
                        + " scan for top " + intent.limit()
                        + " opportunities. Review the ranked opportunities and agent explanations.",
                "result", result
        );
    }

    public record AskRequest(@NotBlank String message, Integer limit) {
    }
}
