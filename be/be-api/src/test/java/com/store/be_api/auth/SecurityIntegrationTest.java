package com.store.be_api.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.be_api.user.*;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:security;MODE=PostgreSQL",
        "store.limits.account=2", "store.limits.login=20"})
@AutoConfigureMockMvc
@Transactional
class SecurityIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Autowired PasswordEncoder encoder;
    @Autowired ObjectMapper json;

    private User create(UserRole role) {
        return users.saveAndFlush(User.builder().email(UUID.randomUUID() + "@example.com")
                .passwordHash(encoder.encode("legacy123")).role(role).build());
    }

    private String bearer(User u) {
        return "Bearer " + jwt.generateToken(u);
    }

    private org.springframework.test.web.servlet.ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/auth/login").contentType("application/json")
                .content(json.writeValueAsBytes(java.util.Map.of("email", email, "password", password))));
    }

    @Test
    void anonymousAndCustomerAccessAreDistinct() throws Exception {
        mvc.perform(get("/cart")).andExpect(status().isUnauthorized()).andExpect(header().string("WWW-Authenticate","Bearer"));
        mvc.perform(get("/users/me").header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/check-email")).andExpect(status().isUnauthorized());
        mvc.perform(get("/products")).andExpect(status().isOk());
        var customer = bearer(create(UserRole.CUSTOMER));
        for (var path : java.util.List.of("/users/admin","/orders/admin","/orders/admin/cancellations",
                "/admin/revenue","/coupons/admin","/brands/admin","/categories/admin")) {
            mvc.perform(get(path).header("Authorization", customer)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/products").header("Authorization", customer)).andExpect(status().isForbidden());
        mvc.perform(get("/users/admin").header("Authorization", bearer(create(UserRole.ADMIN))))
                .andExpect(status().isOk());
    }

    @Test
    void lockAndRoleChangesInvalidateExistingSessions() throws Exception {
        User admin = create(UserRole.ADMIN);
        User customer = create(UserRole.CUSTOMER);
        var adminToken = bearer(admin);
        var token = bearer(customer);
        mvc.perform(get("/users/me").header("Authorization", token)).andExpect(status().isOk());
        for (boolean active : new boolean[]{false, true}) {
            mvc.perform(patch("/users/admin/{id}/status", customer.getId()).header("Authorization",adminToken)
                    .contentType("application/json").content("{\"status\":" + active + "}")).andExpect(status().isOk());
            users.flush();
            mvc.perform(get("/users/me").header("Authorization", token)).andExpect(status().isUnauthorized());
            if (!active) login(customer.getEmail(), "legacy123").andExpect(status().isUnauthorized());
        }
        login(customer.getEmail().toUpperCase(java.util.Locale.ROOT), "legacy123").andExpect(status().isOk());
        var replacement = bearer(customer);
        mvc.perform(patch("/users/admin/{id}/role", customer.getId()).header("Authorization", adminToken)
                .contentType("application/json").content("{\"role\":\"ADMIN\"}")).andExpect(status().isOk());
        mvc.perform(get("/users/admin").header("Authorization", replacement)).andExpect(status().isUnauthorized());
        mvc.perform(patch("/users/admin/{id}/role", admin.getId()).header("Authorization", adminToken)
                .contentType("application/json").content("{\"role\":\"CUSTOMER\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void failedLoginsAreLimitedAndDoNotDiscloseAccountStatus() throws Exception {
        var user = create(UserRole.CUSTOMER);
        login(user.getEmail(), "wrong").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Email hoặc mật khẩu không đúng"));
        login(user.getEmail().toUpperCase(java.util.Locale.ROOT), "wrong").andExpect(status().isUnauthorized());
        login(user.getEmail(), "legacy123").andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        login("missing@example.com", "wrong").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Email hoặc mật khẩu không đúng"));
    }

    @Test
    void registrationValidatesAndAlwaysCreatesCustomer() throws Exception {
        for (String password : java.util.List.of("short", "á".repeat(37))) {
            mvc.perform(post("/auth/register").contentType("application/json")
                    .content(json.writeValueAsBytes(java.util.Map.of("email","tester@example.com","password",password))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/auth/register").contentType("application/json")
                .content("{\"email\":\"Tester@example.com\",\"password\":\"a long passphrase\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.email").value("tester@example.com"))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER")).andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void onlyConfiguredOriginsMayReadResponses() throws Exception {
        mvc.perform(options("/users/me").header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method","GET").header("Access-Control-Request-Headers","Authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173"));
        mvc.perform(get("/products").header("Origin","https://untrusted.invalid")).andExpect(status().isForbidden());
    }

    @Autowired com.store.be_api.product.ProductRepository products;

    @Test
    void reviewBelongsToAuthenticatedUser() throws Exception {
        User customer = create(UserRole.CUSTOMER);
        var product = products.save(com.store.be_api.product.Product.builder().name("Review test")
                .slug(UUID.randomUUID().toString()).basePrice(java.math.BigDecimal.TEN).stockQty(1).build());
        mvc.perform(post("/reviews/product/{id}", product.getId()).header("Authorization", bearer(customer))
                .contentType("application/json").content("{\"rating\":5,\"title\":\"Test\",\"content\":\"Great product\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.userId").value(customer.getId().toString()));
    }

    @Test
    void requestLimitIsEnforcedBeforeValidation() throws Exception {
        for (int i = 0; i < 10; i++) {
            mvc.perform(post("/auth/register").with(req -> { req.setRemoteAddr("192.0.2.5"); return req; })
                    .contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/auth/register").with(req -> { req.setRemoteAddr("192.0.2.5"); return req; })
                .contentType("application/json").content("{}")).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void tokenConfigurationAndExpirationAreChecked() {
        assertThatThrownBy(() -> new JwtService("short", 60000)).isInstanceOf(IllegalArgumentException.class);
        String signingSecret = UUID.randomUUID().toString();
        var service = new JwtService(signingSecret, 60000);
        var key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(signingSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var expired = io.jsonwebtoken.Jwts.builder().issuer("instrument-store").subject(UUID.randomUUID().toString())
                .issuedAt(java.util.Date.from(Instant.now().minusSeconds(120)))
                .expiration(java.util.Date.from(Instant.now().minusSeconds(60))).signWith(key).compact();
        assertThatThrownBy(() -> service.parseClaims(expired)).isInstanceOf(io.jsonwebtoken.ExpiredJwtException.class);
    }

    @Test
    void fixedWindowsExpireAndSuccessfulLoginClearsAccountLimit() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.EPOCH);
        var limits = new RequestLimits(clock, 3, 1, 1, 1);
        assertThat(limits.request("client","/auth/login")).isZero();
        assertThat(limits.request("client","/auth/login")).isEqualTo(60);
        assertThat(limits.request("client","/auth/register")).isZero();
        assertThat(limits.request("client","/products")).isEqualTo(60);
        assertThat(limits.loginAttempt("user")).isZero();
        assertThat(limits.loginAttempt("user")).isEqualTo(300);
        limits.successfulLogin("user");
        assertThat(limits.loginAttempt("user")).isZero();
        when(clock.instant()).thenReturn(Instant.ofEpochSecond(60));
        assertThat(limits.request("client","/auth/login")).isZero();
        assertThat(limits.request("client","/auth/register")).isEqualTo(540);
    }
}
