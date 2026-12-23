package com.store.be_api.auth;

import com.store.be_api.config.StoreSmtp;
import com.store.be_api.user.UserRepository;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:signup;MODE=PostgreSQL",
        "store.scheduling.enabled=false", "store.mail.enabled=true", "SMTP_FROM=store@example.test",
        "app.frontend-base-url=https://shop.example.test/"})
@AutoConfigureMockMvc
class RegistrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired UserRepository users;
    @MockitoSpyBean StoreSmtp smtp;
    final JavaMailSenderImpl mail = mock(JavaMailSenderImpl.class);
    final String email = UUID.randomUUID() + "@example.test";

    @Test void removesGroupingSpacesOnlyForGmail() {
        String grouped = "abcd efgh ijkl mnop";
        assertThat(new StoreSmtp("smtp.gmail.com", 587, "user", grouped).sender().getPassword())
                .isEqualTo("abcdefghijklmnop");
        assertThat(new StoreSmtp("smtp.example.test", 587, "user", grouped).sender().getPassword())
                .isEqualTo(grouped);
    }

    @BeforeEach void setup() {
        when(mail.getHost()).thenReturn("smtp.example.test");
        doReturn(mail).when(smtp).sender();
    }

    private ResultActions register() throws Exception {
        return mvc.perform(post("/auth/register").contentType("application/json").content("""
            {"email":"%s","password":"a long passphrase","role":"ADMIN"}
            """.formatted(email.toUpperCase(java.util.Locale.ROOT))));
    }

    private String sentToken() {
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly(email);
        String text = message.getValue().getText();
        assertThat(text).doesNotContain("a long passphrase");
        var matcher = Pattern.compile("https://shop\\.example\\.test/verify-email#([a-f0-9]{64})").matcher(text);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private ResultActions confirm(String token) throws Exception {
        return mvc.perform(post("/auth/verify-email").contentType("application/json")
                .content("{\"token\":\"" + token + "\"}"));
    }

    private ResultActions login() throws Exception {
        return mvc.perform(post("/auth/login").contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"a long passphrase\"}"));
    }

    @Test void onlyConfirmedCustomerCanLogin() throws Exception {
        register().andExpect(status().isOk()).andExpect(jsonPath("$.verificationRequired").value(true))
                .andExpect(jsonPath("$.token").doesNotExist());
        assertThat(users.existsByEmailIgnoreCase(email)).isFalse();
        login().andExpect(status().isUnauthorized());
        String token = sentToken();
        confirm("0".repeat(64)).andExpect(status().isBadRequest());
        confirm(token).andExpect(status().isNoContent());
        confirm(token).andExpect(status().isBadRequest());
        login().andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.user.email").value(email)).andExpect(jsonPath("$.token").isNotEmpty());
        register().andExpect(status().isConflict());
    }

    @Test void resendRotatesLinkAndRejectsExpiredTokens() throws Exception {
        register().andExpect(status().isOk());
        String first = sentToken();
        register().andExpect(status().isTooManyRequests());
        db.update("UPDATE pending_registrations SET sent_at=? WHERE email=?", OffsetDateTime.now().minusMinutes(2),email);
        clearInvocations(mail);
        register().andExpect(status().isOk());
        String second = sentToken();
        confirm(first).andExpect(status().isBadRequest());
        db.update("UPDATE pending_registrations SET expires_at=? WHERE email=?", OffsetDateTime.now().minusMinutes(1),email);
        confirm(second).andExpect(status().isBadRequest());
        assertThat(users.existsByEmailIgnoreCase(email)).isFalse();
    }

    @Test void mailFailureAllowsRetry() throws Exception {
        doThrow(new MailSendException("offline")).doNothing().when(mail).send(any(SimpleMailMessage.class));
        register().andExpect(status().isServiceUnavailable());
        assertThat(users.existsByEmailIgnoreCase(email)).isFalse();
        register().andExpect(status().isOk());
    }
}
