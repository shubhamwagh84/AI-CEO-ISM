package com.aiceo.ism.marketdepth;

import jakarta.validation.constraints.NotBlank;

public record MarketDepthSubscribeRequest(@NotBlank String symbol) {
}
