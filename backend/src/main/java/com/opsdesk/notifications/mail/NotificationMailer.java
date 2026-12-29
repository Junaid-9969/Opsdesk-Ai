package com.opsdesk.notifications.mail;

import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.notifications.service.NotificationRepository;
import com.opsdesk.notifications.service.StoredNotification;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Sends the e-mail copy of a notification, off the request thread, and records the truth in {@code email_status}:
 * {@code SENT} or {@code FAILED} when an SMTP server is configured, {@code LOG_ONLY} when it is not. Nothing is ever
 * reported as sent that was not handed to the mail server, and a mail problem never affects anything else.
 */
@Component
public class NotificationMailer {

    private static final Logger log = LoggerFactory.getLogger(NotificationMailer.class);

    private final ObjectProvider<JavaMailSender> senders;
    private final Environment environment;
    private final OpsDeskProperties properties;
    private final NotificationRepository repository;
    private final JdbcClient jdbc;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1_000), runnable -> {
                Thread thread = new Thread(runnable, "notification-mail");
                thread.setDaemon(true);
                return thread;
            });

    public NotificationMailer(ObjectProvider<JavaMailSender> senders, Environment environment,
                              OpsDeskProperties properties, NotificationRepository repository, JdbcClient jdbc) {
        this.senders = senders;
        this.environment = environment;
        this.properties = properties;
        this.repository = repository;
        this.jdbc = jdbc;
    }

    /** True when a mail server host is configured (Spring creates a sender bean even for an empty host). */
    public boolean smtpConfigured() {
        String host = environment.getProperty("spring.mail.host");
        return host != null && !host.isBlank() && senders.getIfAvailable() != null;
    }

    /** @param rows only the notifications whose type has e-mail switched on */
    public void deliver(List<StoredNotification> rows) {
        if (rows.isEmpty()) {
            return;
        }
        if (!smtpConfigured()) {
            log.info("{} notification e-mail(s) were not sent because no SMTP server is configured (recorded as LOG_ONLY)", rows.size());
            run(rows, () -> rows.forEach(row -> repository.setEmailStatus(row.id(), "LOG_ONLY")));
            return;
        }
        for (StoredNotification row : rows) {
            run(List.of(row), () -> send(row));
        }
    }

    private void run(List<StoredNotification> rows, Runnable task) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException ex) {
            log.warn("The e-mail queue is full; {} message(s) were not sent", rows.size());
            rows.forEach(row -> safeStatus(row, "FAILED"));
        }
    }

    private void send(StoredNotification row) {
        try {
            Optional<String> address = jdbc.sql("SELECT email FROM users WHERE id = :id AND status = 'ACTIVE'")
                    .param("id", row.userId()).query(String.class).optional();
            if (address.isEmpty()) {
                repository.setEmailStatus(row.id(), "FAILED");
                return;
            }
            MailComposer.Message message = MailComposer.compose(properties.mail().from(), address.get(), row.title(),
                    row.body(), row.ticketId(), properties.mail().baseUrl());
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setFrom(message.from());
            mail.setTo(message.to());
            mail.setSubject(message.subject());
            mail.setText(message.text());
            senders.getObject().send(mail);
            repository.setEmailStatus(row.id(), "SENT");
        } catch (RuntimeException ex) {
            // the address is deliberately not logged
            log.warn("E-mail for notification {} failed: {}", row.id(), ex.getClass().getSimpleName());
            safeStatus(row, "FAILED");
        }
    }

    private void safeStatus(StoredNotification row, String status) {
        try {
            repository.setEmailStatus(row.id(), status);
        } catch (RuntimeException ex) {
            log.warn("Could not record the e-mail status of notification {}", row.id());
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
