package com.store.be_api.academy;

import com.store.be_api.config.StoreSmtp;
import com.store.be_api.payment.PayOSProperties;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class AcademyMail {
    private final JdbcTemplate db;
    private final StoreSmtp smtp;
    private final PayOSProperties web;
    @Value("${store.mail.enabled:true}") private boolean enabled;
    @Value("${SMTP_FROM:${SMTP_USERNAME:}}") private String from;

    private static final String ELIGIBLE = """
            FROM academy_notifications n JOIN users u ON u.id=n.recipient
            WHERE u.status AND (NOT n.admin_only OR lower(u.role)='admin')
            AND NOT n.retired AND n.sent_at IS NULL AND n.next_attempt IS NOT NULL
            AND n.visible_at<=CURRENT_TIMESTAMP AND (n.expires_at IS NULL OR n.expires_at>CURRENT_TIMESTAMP)
            """;

    @Scheduled(fixedDelay=30000, initialDelay=15000)
    public void deliver() {
        if (enabled && !smtp.sender().getHost().isBlank() && !from.isBlank())
            dispatch(smtp.sender(),from);
    }

    void dispatch(MailSender sender, String address) {
        var ids = db.queryForList("SELECT n.id " + ELIGIBLE + """
                AND n.next_attempt<=CURRENT_TIMESTAMP
                ORDER BY n.expires_at ASC NULLS LAST,n.next_attempt,n.id LIMIT 20
                """,Long.class);
        for (var id : ids) {
            // Claim before sending. A stopped worker releases the message after five minutes.
            if (db.update("""
                    UPDATE academy_notifications SET attempts=attempts+1,next_attempt=?
                    WHERE id=? AND NOT retired AND sent_at IS NULL AND next_attempt<=CURRENT_TIMESTAMP
                    """,OffsetDateTime.now().plusMinutes(5),id)!=1) continue;
            var mail = db.query("SELECT n.kind,n.admin_only,n.title,n.message,u.email " + ELIGIBLE + " AND n.id=?",
                    (r,i)->{
                        var item = new SimpleMailMessage();
                        item.setFrom(address);
                        item.setTo(r.getString("email"));
                        item.setSubject("[Duy Nguyễn] "+r.getString("title"));
                        item.setText(r.getString("message")+"\n\nXem chi tiết tại "+
                                web.getFrontendBaseUrl().replaceAll("/+$","")+
                                AcademyNotifications.path(r.getString("kind"),r.getBoolean("admin_only")));
                        return item;
                    },id);
            if (mail.isEmpty()) continue;
            try {
                sender.send(mail.get(0));
            } catch (org.springframework.mail.MailException ex) {
                log.warn("Academy notification {} pending retry ({})",id,ex.getClass().getSimpleName());
                continue;
            }
            db.update("UPDATE academy_notifications SET sent_at=CURRENT_TIMESTAMP WHERE id=?",id);
        }
    }
}
