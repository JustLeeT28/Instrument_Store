package com.store.be_api.auth;

import com.store.be_api.auth.dto.AuthResponse;
import com.store.be_api.auth.dto.LoginRequest;
import com.store.be_api.auth.dto.RegisterRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final RegistrationService registration;

    public record Confirmation(@NotBlank @Pattern(regexp = "[0-9a-f]{64}") String token) {}
    public record RegistrationPending(boolean verificationRequired) {}

    @PostMapping("/register")
    public RegistrationPending register(@Valid @RequestBody RegisterRequest request) {
        registration.register(request);
        return new RegistrationPending(true);
    }

    @PostMapping("/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@Valid @RequestBody Confirmation request) {
        registration.confirm(request.token());
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }
}
