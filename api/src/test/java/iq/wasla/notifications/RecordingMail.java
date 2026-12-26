package iq.wasla.notifications;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import iq.wasla.common.mail.EmailSender;
import iq.wasla.common.mail.MailSendException;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** The mail sender of the notification tests: keeps each email, or fails like a provider that is down. */
final class RecordingMail implements EmailSender {

    record Sent(String to, String subject, String text, String html) {
    }

    final List<Sent> sent = new CopyOnWriteArrayList<>();
    volatile boolean failing;

    @Override
    public void send(String to, String subject, String textBody, String htmlBody) {
        if (failing) {
            throw new MailSendException("The test's mail provider is down");
        }
        sent.add(new Sent(to, subject, textBody, htmlBody));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {

        @Bean
        @Primary
        RecordingMail recordingMail() {
            return new RecordingMail();
        }
    }
}
