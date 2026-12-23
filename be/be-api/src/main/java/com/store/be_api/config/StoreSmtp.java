package com.store.be_api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

@Component
public class StoreSmtp {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(StoreSmtp.class);
    @Value("${store.mail.enabled:true}") private boolean enabled;
    private final JavaMailSenderImpl sender = new JavaMailSenderImpl();

    public JavaMailSenderImpl sender() { return sender; }

    @EventListener(ApplicationReadyEvent.class)
    public void checkConnection() {
        if (!enabled || sender.getHost() == null || sender.getHost().isBlank()) return;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                sender.testConnection();
                log.info("SMTP connection verified");
            } catch (Exception ex) {
                log.warn("SMTP connection failed ({})", ex.getClass().getSimpleName());
            }
        });
    }

    public StoreSmtp(
            @Value("${SMTP_HOST:}") String host,
            @Value("${SMTP_PORT:587}") int port,
            @Value("${SMTP_USERNAME:}") String username,
            @Value("${SMTP_PASSWORD:}") String password) {
        sender.setHost(host);
        sender.setPort(port);
        sender.setUsername(username);
        // Google displays app passwords in groups of four characters.
        sender.setPassword("smtp.gmail.com".equalsIgnoreCase(host)
                ? password.replaceAll("\\s+", "") : password);
        var props = sender.getJavaMailProperties();
        props.setProperty("mail.smtp.auth", "true");
        props.setProperty("mail.smtp.starttls.required", "true");
        props.setProperty("mail.smtp.starttls.enable", "true");
        props.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        for (String name : new String[]{"connectiontimeout","timeout","writetimeout"}) {
            props.setProperty("mail.smtp." + name, "8000");
        }
    }
}
