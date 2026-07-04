package com.aiceo.ism.deals;

import jakarta.validation.constraints.NotBlank;

public record InstitutionalDealUploadRequest(
        @NotBlank String dealType,
        @NotBlank String rawJson
) {
}
