package com.opspilot.api;

import com.opspilot.api.dto.AuthDtos;
import com.opspilot.api.dto.UserDtos;
import com.opspilot.domain.enums.AuditOutcome;
import com.opspilot.security.CurrentUser;
import com.opspilot.security.SecurityUser;
import com.opspilot.service.AuditService;
import com.opspilot.service.AuthService;
import com.opspilot.util.WebRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    public AuthController(AuthService authService, AuditService auditService, CurrentUser currentUser) {
        this.authService = authService;
        this.auditService = auditService;
        this.currentUser = currentUser;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthDtos.AuthResponse> register(
            @Valid @RequestBody AuthDtos.RegisterRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.register(request, WebRequests.clientIp(httpRequest)));
    }

    /** First-run setup only: requires the deployment bootstrap token and an empty installation. */
    @PostMapping("/bootstrap")
    public ResponseEntity<AuthDtos.AuthResponse> bootstrap(
            @Valid @RequestBody AuthDtos.BootstrapRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.bootstrap(request, WebRequests.clientIp(httpRequest)));
    }

    /** Public: tells the sign-up screen whether first-run setup is possible. */
    @GetMapping("/registration")
    public AuthDtos.RegistrationStatus registration() {
        return authService.registrationStatus();
    }

    @PostMapping("/login")
    public AuthDtos.AuthResponse login(
            @Valid @RequestBody AuthDtos.LoginRequest request,
            HttpServletRequest httpRequest) {
        return authService.login(request, WebRequests.clientIp(httpRequest));
    }

    @GetMapping("/me")
    public UserDtos.UserSummary me() {
        return authService.me(currentUser.require());
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody AuthDtos.ChangePasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.changePassword(currentUser.require(), request, WebRequests.clientIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    /**
     * Stateless logout: the client discards the token. The token stays valid until
     * it expires, which is why access tokens are short lived and never stored in
     * browser-persistent storage beyond the configured session lifetime.
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
        SecurityUser principal = currentUser.require();
        auditService.recordUserAction(principal, "LOGOUT", "AUTH", principal.id(),
                AuditOutcome.SUCCESS, "Client discarded its access token", WebRequests.clientIp(httpRequest));
        return ResponseEntity.noContent().build();
    }
}
