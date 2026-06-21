package com.aiceo.ism.settings;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;
import com.aiceo.ism.auth.UserProfile;

@RestController
@RequestMapping("/api/admin/settings")
public class AppSettingsController {
    private final AuthService authService;
    private final AppSettingsService settingsService;

    public AppSettingsController(AuthService authService, AppSettingsService settingsService) {
        this.authService = authService;
        this.settingsService = settingsService;
    }

    @GetMapping
    List<AppSetting> list(@RequestHeader("Authorization") String authorization) {
        authService.requireAdmin(authorization);
        return settingsService.list();
    }

    @PutMapping("/{key}")
    AppSetting update(
            @RequestHeader("Authorization") String authorization,
            @PathVariable String key,
            @Valid @RequestBody UpdateSettingRequest request
    ) {
        UserProfile admin = authService.requireAdmin(authorization);
        return settingsService.update(key, request.value(), admin.id());
    }

    public record UpdateSettingRequest(@NotBlank String value) {
    }
}
