package com.aiceo.ism.ai;

import org.springframework.stereotype.Component;

@Component
public class AiRunContext {
    private final ThreadLocal<String> scanId = new ThreadLocal<>();

    public void setScanId(String value) {
        scanId.set(value);
    }

    public String scanId() {
        return scanId.get();
    }

    public void clear() {
        scanId.remove();
    }
}
