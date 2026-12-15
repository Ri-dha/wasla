package iq.wasla.common.web;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.ForwardedHeaderFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Applies {@code Forwarded} / {@code X-Forwarded-*} headers only when they come from a trusted
 * proxy ({@code wasla.security.trusted-proxies}); from anyone else they are stripped.
 *
 * <p>This replaces {@code server.forward-headers-strategy: framework}, which believes those
 * headers from any peer: a client could then pick its own remote address (and dodge the per-IP
 * rate limit, NFR-05), scheme and host. Behind a trusted proxy, Spring's
 * {@link ForwardedHeaderFilter} still does the scheme/host/port work, so redirects, generated
 * links and "is this request secure" stay correct. The remote address is the exception: Spring
 * takes the left-most {@code X-Forwarded-For} entry, which the client controls, so
 * {@code getRemoteAddr()} is overridden with the answer from {@link ClientAddressResolver}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TrustedForwardedHeaderFilter extends OncePerRequestFilter {

    private final ClientAddressResolver clientAddresses;
    private final ForwardedHeaderFilter apply = new ForwardedHeaderFilter();
    private final ForwardedHeaderFilter strip = new ForwardedHeaderFilter();

    public TrustedForwardedHeaderFilter(ClientAddressResolver clientAddresses) {
        this.clientAddresses = clientAddresses;
        this.strip.setRemoveOnly(true);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!clientAddresses.isFromTrustedProxy(request)) {
            strip.doFilter(request, response, chain);
            return;
        }
        String clientAddress = clientAddresses.resolve(request);
        apply.doFilter(request, response, (forwarded, res) -> chain.doFilter(
                new HttpServletRequestWrapper((HttpServletRequest) forwarded) {
                    @Override
                    public String getRemoteAddr() {
                        return clientAddress;
                    }

                    @Override
                    public String getRemoteHost() {
                        return clientAddress;
                    }
                }, res));
    }
}
