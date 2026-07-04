package com.aiceo.ism.deals;

import jakarta.validation.constraints.NotBlank;

public record InstitutionalFlowUploadRequest(
        @NotBlank String rawJson
) {
}
