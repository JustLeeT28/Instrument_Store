package com.store.be_api.auth;

import com.store.be_api.auth.dto.AuthResponse;
import com.store.be_api.auth.dto.LoginRequest;
import com.store.be_api.auth.dto.UserResponse;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    private final RequestLimits limits;
    private final String dummyHash;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService, RequestLimits limits) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.limits = limits;
        this.dummyHash = passwordEncoder.encode(java.util.UUID.randomUUID().toString());
    }

    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail().strip().toLowerCase(java.util.Locale.ROOT);
        long retry = limits.loginAttempt(email);
        if (retry > 0) throw new LoginThrottled(retry);

        var matches = userRepository.findTop2ByEmailIgnoreCase(email);
        // Preserve exact login for legacy accounts with different casing.
        User user = switch (matches.size()) {
            case 0 -> null;
            case 1 -> matches.getFirst();
            default -> userRepository.findByEmail(request.getEmail()).orElse(null);
        };
        boolean valid = passwordEncoder.matches(request.getPassword(), user == null ? dummyHash : user.getPasswordHash());
        if (!valid || user == null || !user.isStatus()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng");
        }
        limits.successfulLogin(email);
        String token = jwtService.generateToken(user);
        return AuthResponse.builder()
                .token(token)
                .user(UserResponse.fromUser(user, null))
                .build();
    }
}
