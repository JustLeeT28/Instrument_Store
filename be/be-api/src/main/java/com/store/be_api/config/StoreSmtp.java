package com.store.be_api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

@Component
public class StoreSmtp {
    private final JavaMailSenderImpl sender = new JavaMailSenderImpl();

    public JavaMailSenderImpl sender() { return sender; }

    public StoreSmtp(
            @Value("${SMTP_HOST:}") String host,
            @Value("${SMTP_PORT:587}") int port,
            @Value("${SMTP_USERNAME:}") String username,
            @Value("${SMTP_PASSWORD:}") String password) {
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
}
