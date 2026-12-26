package iq.wasla.notifications;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param emailEnabled           false: no notice is emailed and waiting emails are dropped; in-app notices stay
 * @param emailRetryAfter        an email claimed this long ago and not marked sent is tried again
 * @param emailMaxAttempts       tries before an email is given up
 * @param applicationEmailWindow after an application email, how long further applications to the campaign wait for one grouped email
 * @param dueReminderDays        days before a payment's due date that the brand is reminded
 * @param confirmReminderDays    days before a marked payment confirms itself that the creator is reminded
 */
@ConfigurationProperties("wasla.notifications")
public record NotificationProperties(
        Boolean emailEnabled,
        Duration emailRetryAfter,
        Integer emailMaxAttempts,
        Duration applicationEmailWindow,
        Integer dueReminderDays,
        Integer confirmReminderDays) {

    public NotificationProperties {
        if (emailEnabled == null) {
            emailEnabled = true;
        }
        if (emailRetryAfter == null) {
            emailRetryAfter = Duration.ofMinutes(5);
        }
        if (emailMaxAttempts == null || emailMaxAttempts < 1) {
            emailMaxAttempts = 3;
        }
        if (applicationEmailWindow == null) {
            applicationEmailWindow = Duration.ofHours(1);
        }
        if (dueReminderDays == null || dueReminderDays < 1) {
            dueReminderDays = 3;
        }
        if (confirmReminderDays == null || confirmReminderDays < 1) {
            confirmReminderDays = 3;
        }
    }
}
