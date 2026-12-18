package com.assetcare.mail;

import com.assetcare.common.AppProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class MailService {
    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final JavaMailSender sender;
    private final AppProperties properties;
    private final MeterRegistry metrics;

    MailService(JavaMailSender sender, AppProperties properties, MeterRegistry metrics) {
        this.sender = sender;
        this.properties = properties;
        this.metrics = metrics;
    }

    /** A mail outage must not fail the request. The user can ask for a new message. */
    public void send(String to, String subject, String text) {
        var message = new SimpleMailMessage();
        message.setFrom(properties.mailFrom());
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        try {
            sender.send(message);
        } catch (MailException e) {
            metrics.counter("assetcare.mail.failures").increment();
            log.error("Could not send \"{}\": {}", subject, e.getMessage());
        }
    }

    /** The token travels in the URL fragment so it stays out of server logs. */
    public String link(String path, String token) {
        return properties.webOrigin() + "/" + path + "#token=" + token;
    }
}
