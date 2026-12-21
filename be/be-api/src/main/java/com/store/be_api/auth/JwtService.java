package com.store.be_api.auth;

import com.store.be_api.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private static final String ISSUER = "instrument-store";
    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(@Value("${jwt.secret}") String secret, @Value("${jwt.expiration-ms}") long expirationMs) {
        if (secret.isBlank() || secret.getBytes(StandardCharsets.UTF_8).length < 32 || expirationMs < 1000 || expirationMs > 86_400_000L) {
            throw new IllegalArgumentException("Invalid JWT configuration");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(user.getId().toString())
                .claim("sessionVersion", user.getSessionVersion())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(expirationMs)))
                .signWith(signingKey)
                .compact();
    }

    public Claims parseClaims(String token) {
        Claims claims = Jwts.parser().verifyWith(signingKey).requireIssuer(ISSUER)
                .build().parseSignedClaims(token).getPayload();
        if (claims.getExpiration() == null || claims.getIssuedAt() == null ||
                claims.getIssuedAt().after(new Date()) || !claims.getExpiration().after(claims.getIssuedAt()) ||
                claims.getExpiration().getTime() - claims.getIssuedAt().getTime() > expirationMs + 999) {
            throw new IllegalArgumentException("Invalid token lifetime");
        }
        return claims;
    }
}
