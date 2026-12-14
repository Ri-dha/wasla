package iq.wasla.common.logging;

import static net.logstash.logback.argument.StructuredArguments.kv;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Puts correlationId, httpMethod and httpPath on every log line of a request and writes one
 * access line per request. Errors, client errors and requests slower than 1 second log at
 * INFO; everything else at DEBUG (SRS "Logging").
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String CORRELATION_HEADER = "X-Request-Id";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Logger ACCESS = LoggerFactory.getLogger("iq.wasla.access");
    private static final long SLOW_MS = 1_000;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(CORRELATION_HEADER);
        String correlationId = incoming != null && SAFE_ID.matcher(incoming).matches()
                ? incoming
                : UUID.randomUUID().toString();
        long start = System.nanoTime();
        MDC.put("correlationId", correlationId);
        MDC.put("httpMethod", request.getMethod());
        MDC.put("httpPath", request.getRequestURI());
        response.setHeader(CORRELATION_HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - start) / 1_000_000;
            int status = response.getStatus();
            if (status >= 400 || durationMs > SLOW_MS) {
                ACCESS.info("{} {} {} {}", request.getMethod(), request.getRequestURI(), kv("httpStatus", status), kv("durationMs", durationMs));
            } else if (ACCESS.isDebugEnabled()) {
                ACCESS.debug("{} {} {} {}", request.getMethod(), request.getRequestURI(), kv("httpStatus", status), kv("durationMs", durationMs));
            }
            MDC.clear();
        }
    }
}
