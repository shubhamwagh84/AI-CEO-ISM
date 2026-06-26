package com.aiceo.ism.auth;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUsersController {
    private final AuthService authService;

    public AdminUsersController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    List<UserProfile> listUsers(@RequestHeader("Authorization") String authorization) {
        authService.requireAdmin(authorization);
        return authService.listUsers();
    }

    @PostMapping
    UserProfile createUser(@RequestHeader("Authorization") String authorization, @Valid @RequestBody CreateUserRequest request) {
        authService.requireAdmin(authorization);
        return authService.createUser(
                request.name(),
                request.email(),
                request.mobile(),
                request.alias(),
                request.passkey(),
                request.role()
        );
    }

    @RequestMapping(path = "/{userId}/status", method = {RequestMethod.PATCH, RequestMethod.POST})
    UserProfile updateStatus(
            @RequestHeader("Authorization") String authorization,
            @PathVariable("userId") UUID userId,
            @Valid @RequestBody UpdateStatusRequest request
    ) {
        authService.requireAdmin(authorization);
        return authService.updateStatus(userId, request.status());
    }

    @RequestMapping(path = "/{userId}/passkey", method = {RequestMethod.PATCH, RequestMethod.POST})
    UserProfile resetPasskey(
            @RequestHeader("Authorization") String authorization,
            @PathVariable("userId") UUID userId,
            @Valid @RequestBody ResetPasskeyRequest request
    ) {
        authService.requireAdmin(authorization);
        return authService.resetPasskey(userId, request.passkey());
    }

    public record CreateUserRequest(
            @NotBlank String name,
            @NotBlank @Email String email,
            @NotBlank String mobile,
            String alias,
            UserRole role,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "Passkey must be exactly 6 digits") String passkey
    ) {
        public CreateUserRequest {
            role = role == null ? UserRole.VIEWER : role;
            alias = alias == null || alias.isBlank() ? email : alias;
        }
    }

    public record UpdateStatusRequest(UserStatus status) {
        public UpdateStatusRequest {
            status = status == null ? UserStatus.ACTIVE : status;
        }
    }

    public record ResetPasskeyRequest(
            @NotBlank @Pattern(regexp = "\\d{6}", message = "Passkey must be exactly 6 digits") String passkey
    ) {
    }
}
