package com.aiceo.ism.deals;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;

@RestController
@RequestMapping("/api/institutional-deals")
public class InstitutionalDealController {
    private final InstitutionalDealService institutionalDealService;
    private final InstitutionalFlowInputService institutionalFlowInputService;
    private final AuthService authService;

    public InstitutionalDealController(
            InstitutionalDealService institutionalDealService,
            InstitutionalFlowInputService institutionalFlowInputService,
            AuthService authService
    ) {
        this.institutionalDealService = institutionalDealService;
        this.institutionalFlowInputService = institutionalFlowInputService;
        this.authService = authService;
    }

    @GetMapping("/latest")
    InstitutionalDealUploadResponse latest(
            @RequestHeader("Authorization") String authorization,
            @RequestParam(name = "dealType", defaultValue = "BULK_DEAL") String dealType
    ) {
        authService.profileFromAuthorization(authorization);
        return institutionalDealService.latest(dealType);
    }

    @PostMapping("/latest")
    InstitutionalDealUploadResponse replaceLatest(
            @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody InstitutionalDealUploadRequest request
    ) {
        authService.requireAdmin(authorization);
        return institutionalDealService.replaceLatest(request.dealType(), request.rawJson());
    }

    @GetMapping("/flow/latest")
    InstitutionalFlowUploadResponse latestFlow(@RequestHeader("Authorization") String authorization) {
        authService.profileFromAuthorization(authorization);
        return institutionalFlowInputService.latest();
    }

    @PostMapping("/flow/latest")
    InstitutionalFlowUploadResponse replaceLatestFlow(
            @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody InstitutionalFlowUploadRequest request
    ) {
        authService.requireAdmin(authorization);
        return institutionalFlowInputService.replaceLatest(request.rawJson());
    }
}
