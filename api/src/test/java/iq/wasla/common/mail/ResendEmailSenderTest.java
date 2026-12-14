package iq.wasla.common.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** SRS EI-05: email goes out through Resend's REST API; NFR-04: no token or key in the logs. */
@ExtendWith(OutputCaptureExtension.class)
class ResendEmailSenderTest {

    private static final String API_KEY = "re_test_key_4f9a1c";
    private static final String TEXT = "Open this link: https://wasla.test/verify?token=secret-token-123";
    private static final String HTML = "<p>Open <a href=\"https://wasla.test/verify?token=secret-token-123\">this</a></p>";

    record Received(String method, String path, Headers headers, String body) {
    }

    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final Deque<Integer> statuses = new ArrayDeque<>();
    private HttpServer server;
    private ResendEmailSender sender;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders(), body));
            int status;
            synchronized (statuses) {
                status = statuses.isEmpty() ? 200 : statuses.removeFirst();
            }
            byte[] response = "{\"id\":\"email-1\",\"message\":\"provider detail\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        sender = new ResendEmailSender(properties("http://127.0.0.1:" + server.getAddress().getPort()));
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static MailProperties properties(String baseUrl) {
        return new MailProperties(MailProperties.Provider.RESEND, "Wasla <no-reply@wasla.test>", API_KEY, baseUrl,
                Duration.ofSeconds(2), Duration.ofMillis(5), null, null, null);
    }

    private void respondWith(Integer... codes) {
        synchronized (statuses) {
            statuses.addAll(List.of(codes));
        }
    }

    private void send() {
        sender.send("sara@example.com", "Confirm \"your\" email — وصلة", TEXT, HTML);
    }

    @Test
    void postsTheEmailAsJsonWithTheBearerKey() {
        send();

        assertThat(received).hasSize(1);
        Received request = received.getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/emails");
        assertThat(request.headers().getFirst("Authorization")).isEqualTo("Bearer " + API_KEY);
        assertThat(request.headers().getFirst("Content-Type")).startsWith("application/json");
        assertThat(request.headers().getFirst("Idempotency-Key")).isNotBlank();

        Map<String, Object> json = JsonParserFactory.getJsonParser().parseMap(request.body());
        assertThat(json).containsOnlyKeys("from", "to", "subject", "html", "text");
        assertThat(json).containsEntry("from", "Wasla <no-reply@wasla.test>")
                .containsEntry("to", "sara@example.com")
                .containsEntry("subject", "Confirm \"your\" email — وصلة")
                .containsEntry("text", TEXT)
                .containsEntry("html", HTML);
    }

    @Test
    void leavesOutHtmlWhenThereIsNone() {
        sender.send("sara@example.com", "Subject", TEXT, null);

        Map<String, Object> json = JsonParserFactory.getJsonParser().parseMap(received.getFirst().body());
        assertThat(json).containsOnlyKeys("from", "to", "subject", "text");
    }

    @Test
    void retriesAfterA500AndThenSucceeds() {
        respondWith(500, 200);

        send();

        assertThat(received).hasSize(2);
        assertThat(received.get(1).body()).isEqualTo(received.get(0).body());
        assertThat(received.get(1).headers().getFirst("Idempotency-Key"))
                .isEqualTo(received.get(0).headers().getFirst("Idempotency-Key"));
    }

    @Test
    void retriesWhenRateLimited() {
        respondWith(429, 503, 202);

        send();

        assertThat(received).hasSize(3);
    }

    @Test
    void givesUpAfterThreeAttempts() {
        respondWith(500, 500, 500, 200);

        assertThatThrownBy(this::send)
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("3 attempts")
                .hasMessageContaining("HTTP 500");
        assertThat(received).hasSize(ResendEmailSender.MAX_ATTEMPTS);
    }

    @Test
    void doesNotRetryARejectedEmail() {
        respondWith(403, 200);

        assertThatThrownBy(this::send).isInstanceOf(MailSendException.class).hasMessageContaining("HTTP 403");
        assertThat(received).hasSize(1);
    }

    @Test
    void retriesAnIoErrorAndThenGivesUp() {
        // Nothing listens on the port any more, so every attempt fails to connect.
        server.stop(0);

        assertThatThrownBy(this::send).isInstanceOf(MailSendException.class).hasMessageContaining("3 attempts");
        assertThat(received).isEmpty();
    }

    @Test
    void neverLogsTheBodyTheRecipientOrTheKey(CapturedOutput output) {
        respondWith(500, 500, 500);
        assertThatThrownBy(this::send).isInstanceOf(MailSendException.class);
        respondWith(403);
        assertThatThrownBy(this::send).isInstanceOf(MailSendException.class);
        send();

        // The failures above were logged, so the capture is not simply empty.
        assertThat(output.getAll()).contains("Resend attempt 3 of 3 failed: HTTP 500");
        assertThat(output.getAll())
                .doesNotContain("secret-token-123")
                .doesNotContain("Open this link")
                .doesNotContain(API_KEY)
                .doesNotContain("sara@example.com")
                .doesNotContain("provider detail");
        assertThat(properties("http://localhost").toString()).doesNotContain(API_KEY);
    }
}
