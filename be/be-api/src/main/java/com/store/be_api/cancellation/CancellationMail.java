package com.store.be_api.cancellation;

import com.store.be_api.payment.PayOSProperties;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.Locale;
import java.text.NumberFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

@Component
@Slf4j
public class CancellationMail {
    private final JdbcTemplate db;
    private final SpringTemplateEngine templates;
    private final PayOSProperties web;
    private final JavaMailSenderImpl sender = new JavaMailSenderImpl();
    private final String admin;
    private final String from;
    private final boolean enabled;

    CancellationMail(JdbcTemplate db, SpringTemplateEngine templates, PayOSProperties web,
            @Value("${store.mail.enabled:true}") boolean enabled,
            @Value("${STORE_ADMIN_EMAIL:}") String admin,
            @Value("${SMTP_FROM:${SMTP_USERNAME:}}") String from,
            @Value("${SMTP_HOST:}") String host,
            @Value("${SMTP_PORT:587}") int port,
            @Value("${SMTP_USERNAME:}") String username,
            @Value("${SMTP_PASSWORD:}") String password) {
        this.db = db;
        this.templates = templates;
        this.web = web;
        this.admin = admin;
        this.from = from;
        this.enabled = enabled && !host.isBlank() && !admin.isBlank() && !from.isBlank();
        if (enabled && !this.enabled) log.warn("Cancellation emails queued until SMTP and STORE_ADMIN_EMAIL are configured");
        sender.setHost(host);
        sender.setPort(port);
        sender.setUsername(username);
        sender.setPassword(password);
        var props = sender.getJavaMailProperties();
        props.setProperty("mail.smtp.auth", "true");
        props.setProperty("mail.smtp.starttls.required", "true");
        props.setProperty("mail.smtp.starttls.enable", "true");
        props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        for (String name : new String[]{"connectiontimeout","timeout","writetimeout"}) {
            props.setProperty("mail.smtp." + name, "8000");
        }
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 15000)
    public void deliver() {
        if (!enabled) return;
        dispatch(sender, admin, from);
    }

    // SMTP is outside the checkout transaction. A crashed worker leaves a short, retryable lease.
    void dispatch(org.springframework.mail.javamail.JavaMailSender mail, String adminEmail, String fromEmail) {
        var ids = db.queryForList("""
                select id from cancellation_mail where sent_at is null and next_attempt <= ?
                order by next_attempt limit 20
                """, UUID.class, OffsetDateTime.now());
        for (UUID id : ids) {
            var now = OffsetDateTime.now();
            if (db.update("""
                    update cancellation_mail set next_attempt=?, attempts=attempts+1
                    where id=? and sent_at is null and next_attempt <= ?
                    """, now.plusMinutes(5), id, now) != 1) continue;
            try {
                var row = db.queryForMap("""
                        select m.event, c.id, c.order_id, c.reason, c.rejection_reason, c.amount,
                               o.order_code, o.payment_method, u.email, u.full_name
                        from cancellation_mail m join cancellation_requests c on m.request_id=c.id
                        join orders o on c.order_id=o.id join users u on c.customer_id=u.id where m.id=?
                        """, id);
                String event = row.get("event").toString();
                boolean toAdmin = event.equals("REQUESTED");
                String title = switch (event) {
                    case "REQUESTED" -> "Yêu cầu hủy đơn hàng";
                    case "REJECTED" -> "Yêu cầu hủy đơn bị từ chối";
                    case "REFUND_PENDING" -> "Đơn đã hủy, đang chờ hoàn tiền";
                    case "REFUNDED" -> "Cửa hàng đã xác nhận chuyển khoản hoàn tiền";
                    case "CANCELLED" -> "Đơn hàng đã hủy";
                    default -> throw new IllegalStateException();
                };
                var context = new Context();
                String code = row.get("order_code") == null ? row.get("order_id").toString() : row.get("order_code").toString();
                context.setVariable("title", title);
                context.setVariable("code", code);
                context.setVariable("amount", NumberFormat.getCurrencyInstance(Locale.forLanguageTag("vi-VN")).format(row.get("amount")));
                context.setVariable("method", row.get("payment_method"));
                context.setVariable("name", row.get("full_name"));
                context.setVariable("reason", toAdmin ? row.get("reason") : row.get("rejection_reason"));
                context.setVariable("link", web.getFrontendBaseUrl().replaceAll("/+$","") +
                        (toAdmin ? "/admin/cancellations?id=" + row.get("id") : "/orders/" + row.get("order_id")));
                var message = mail.createMimeMessage();
                var helper = new MimeMessageHelper(message, "UTF-8");
                helper.setFrom(fromEmail);
                helper.setTo(toAdmin ? adminEmail : row.get("email").toString());
                helper.setSubject("[InstrumentStore] " + title + " #" + code);
                helper.setText(templates.process("cancellation", context), true);
                mail.send(message);
                db.update("update cancellation_mail set sent_at=? where id=?", OffsetDateTime.now(), id);
            } catch (Exception ex) {
                log.warn("Cancellation email {} will retry in 5 minutes ({})", id, ex.getClass().getSimpleName());
            }
        }
    }
}
