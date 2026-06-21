package com.aiceo.ism.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.identity(), request.passkey());
    }

    @GetMapping("/me")
    UserProfile me(@RequestHeader("Authorization") String authorization) {
        return authService.profileFromAuthorization(authorization);
    }

    public record LoginRequest(
            @NotBlank String identity,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "Passkey must be exactly 6 digits") String passkey
    ) {
    }
}
