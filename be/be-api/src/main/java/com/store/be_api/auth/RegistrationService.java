package com.store.be_api.auth;

import com.store.be_api.auth.dto.RegisterRequest;
import com.store.be_api.config.StoreSmtp;
import com.store.be_api.user.User;
import com.store.be_api.user.UserRepository;
import com.store.be_api.user.UserRole;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RegistrationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int VALID_MINUTES = 30;
    private static final Pattern SPECIAL_CHARACTER = Pattern.compile("[\\p{P}\\p{S}]");
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JdbcTemplate db;
    private final StoreSmtp smtp;

    @Value("${store.mail.enabled:true}") private boolean mailEnabled;
    @Value("${SMTP_FROM:${SMTP_USERNAME:}}") private String from;
    @Value("${app.frontend-base-url:http://localhost:5173}") private String frontend;

    @Transactional
    public void register(RegisterRequest request) {
        String email = request.getEmail().strip().toLowerCase(Locale.ROOT);
        String password = request.getPassword();
        if (password.codePointCount(0, password.length()) < 8 ||
                password.codePoints().noneMatch(Character::isUpperCase) ||
                !SPECIAL_CHARACTER.matcher(password).find()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mật khẩu cần ít nhất 8 ký tự, gồm ít nhất 1 chữ hoa và 1 ký tự đặc biệt.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mật khẩu vượt quá 72 byte UTF-8.");
        }
        if (users.existsByEmailIgnoreCase(email)) throw duplicate();
        if (!mailEnabled || from.isBlank() || smtp.sender().getHost().isBlank() || frontend.isBlank()) {
            throw unavailable();
        }

        var now = OffsetDateTime.now();
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        String token = HexFormat.of().formatHex(random);
        // Rotation and delivery share a transaction so a failed resend keeps the previous link valid.
        db.update("DELETE FROM pending_registrations WHERE email=? AND sent_at <= ?", email, now.minusMinutes(1));
        try {
            db.update("""
                    INSERT INTO pending_registrations
                    (email,token_hash,password_hash,full_name,phone,sent_at,expires_at)
                    VALUES (?,?,?,?,?,?,?)
                    """, email, digest(token), encoder.encode(password), request.getFullName(),
                    request.getPhone(), now, now.plusMinutes(VALID_MINUTES));
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ 60 giây giữa hai lần gửi email xác nhận.");
        }

        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("[Duy Nguyễn] Xác nhận đăng ký tài khoản");
        String link = frontend.replaceAll("/+$", "") + "/verify-email#" + token;
        message.setText("""
                Chào bạn,

                Bấm vào liên kết dưới đây để xác nhận email và hoàn tất đăng ký tại Duy Nguyễn.

                %s

                Liên kết chỉ dùng một lần và có hiệu lực trong %d phút.
                Nếu bạn không đăng ký tài khoản này, hãy bỏ qua thư và không chia sẻ liên kết.
                """.formatted(link, VALID_MINUTES));
        try {
            smtp.sender().send(message);
        } catch (MailException ex) {
            throw unavailable();
        }
    }

    @Transactional
    public void confirm(String token) {
        String hash = digest(token);
        var pending = db.query("""
                SELECT email,password_hash,full_name,phone FROM pending_registrations
                WHERE token_hash=? AND expires_at>CURRENT_TIMESTAMP FOR UPDATE
                """, (row, index) -> User.builder()
                .email(row.getString("email")).passwordHash(row.getString("password_hash"))
                .fullName(row.getString("full_name")).phone(row.getString("phone"))
                .role(UserRole.CUSTOMER).status(true).build(), hash);
        if (pending.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Liên kết không hợp lệ, đã được sử dụng hoặc đã hết hạn.");
        }
        User user = pending.getFirst();
        if (users.existsByEmailIgnoreCase(user.getEmail())) throw duplicate();
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw duplicate();
        }
        db.update("DELETE FROM pending_registrations WHERE token_hash=?", hash);
    }

    @Scheduled(fixedDelay = 3600000, initialDelay = 60000)
    public void removeExpired() {
        db.update("DELETE FROM pending_registrations WHERE expires_at <= CURRENT_TIMESTAMP");
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static ResponseStatusException duplicate() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Không thể đăng ký với email này.");
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Chưa thể gửi email xác nhận. Vui lòng thử lại sau.");
    }
}
