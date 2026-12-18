package com.assetcare.mail;

import com.assetcare.common.AppProperties;
import com.assetcare.common.Translator;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class MailService {
    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final Translator translator;
    private final JdbcClient db;
    private final JavaMailSender sender;
    private final AppProperties properties;
    private final MeterRegistry metrics;

    MailService(JavaMailSender sender, AppProperties properties, MeterRegistry metrics, Translator translator,
            JdbcClient db) {
        this.translator = translator;
        this.db = db;
        this.sender = sender;
        this.properties = properties;
        this.metrics = metrics;
    }

    /** A mail outage must not fail the request. The user can ask for a new message. */
    public void send(String to, String subject, String text) {
        // In the recipient's own language when they have an account; links are left as they are.
        var language = db.sql("select language from users where email = ?").param(to).query(String.class)
                .optional().orElse("en");
        subject = translator.translate(language, subject);
        text = text.lines().map(line -> translator.translate(language, line)).collect(Collectors.joining("\n"));
        var message = new SimpleMailMessage();
        message.setFrom(properties.mailFrom());
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            sender.send(message);
        } catch (MailException e) {
            metrics.counter("assetcare.mail.failures").increment();
            log.error("Could not send a message: {}", e.getMessage());
        }
    }

    /** The token travels in the URL fragment so it stays out of server logs. */
    public String link(String path, String token) {
        return properties.webOrigin() + "/" + path + "#token=" + token;
    }
}
