package com.aiceo.ism.settings;

import java.time.OffsetDateTime;

public record AppSetting(
        String key,
        String label,
        String value,
        String valueType,
        String description,
        boolean editable,
        OffsetDateTime updatedAt
) {
}
