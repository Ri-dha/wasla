package iq.wasla.common.mail;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.json.JsonWriter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Sends through Resend's REST API ({@code POST /emails}, SRS EI-05). Each attempt has a timeout;
 * a 5xx, a 429 or an I/O error is retried with a doubling wait, up to {@link #MAX_ATTEMPTS}
 * attempts. All attempts of one email share an Idempotency-Key, so a retry after a lost response
 * does not send it twice.
 *
 * <p>Never logs the recipient, the body or the API key. The JSON is written to bytes here
 * rather than by a message converter, so Spring's debug logging cannot print it either.
 */
class ResendEmailSender implements EmailSender {

    static final int MAX_ATTEMPTS = 3;

    private static final Logger log = LoggerFactory.getLogger(ResendEmailSender.class);

    private final RestClient client;
    private final String from;
    private final Duration retryBackoff;

    ResendEmailSender(MailProperties properties) {
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.timeout())
                .build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(properties.timeout());
        this.client = RestClient.builder()
                .requestFactory(requests)
                .baseUrl(properties.resendBaseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.resendApiKey())
                .build();
        this.from = properties.from();
        this.retryBackoff = properties.retryBackoff();
    }

    @Override
    public void send(String to, String subject, String textBody, String htmlBody) {
        Map<String, String> email = new LinkedHashMap<>();
        email.put("from", from);
        email.put("to", to);
        email.put("subject", subject);
        if (htmlBody != null) {
            email.put("html", htmlBody);
        }
        email.put("text", textBody);
        byte[] json = JsonWriter.standard().writeToString(email).getBytes(StandardCharsets.UTF_8);
        String idempotencyKey = UUID.randomUUID().toString();

        String failure = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            if (attempt > 1) {
                pause(retryBackoff.multipliedBy(1L << (attempt - 2)));
            }
            try {
                int status = post(json, idempotencyKey);
                if (status >= 200 && status < 300) {
                    return;
                }
                failure = "HTTP " + status;
                if (status != 429 && status < 500) {
                    // Any other 4xx (bad key, unverified domain, invalid address) will not improve.
                    throw new MailSendException("Resend rejected the email: " + failure);
                }
            } catch (ResourceAccessException e) {
                // The cause is an I/O error or a timeout; only its type is safe and useful to log.
                Throwable cause = e.getCause() == null ? e : e.getCause();
                failure = cause.getClass().getSimpleName();
            }
            log.warn("Resend attempt {} of {} failed: {}", attempt, MAX_ATTEMPTS, failure);
        }
        throw new MailSendException("Resend did not accept the email after " + MAX_ATTEMPTS + " attempts: " + failure);
    }

    private int post(byte[] json, String idempotencyKey) {
        return client.post()
                .uri("/emails")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", idempotencyKey)
                .body(json)
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private static void pause(Duration wait) {
        try {
            Thread.sleep(wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MailSendException("Interrupted while waiting to retry Resend");
        }
    }
}
