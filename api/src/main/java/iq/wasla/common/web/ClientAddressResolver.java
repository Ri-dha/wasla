package iq.wasla.common.web;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.http.HttpServletRequest;

import iq.wasla.common.security.WaslaSecurityProperties;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Works out which address a request really came from, for per-address rate limiting (NFR-05).
 *
 * <p>In production a request travels browser, reverse proxy (TLS), Next.js, API, so the API's
 * direct peer is the Next.js container and the browser's address is only in
 * {@code X-Forwarded-For}. Anyone can send that header, so it is read only when the direct peer
 * is inside {@code wasla.security.trusted-proxies}. The header is then walked from the right
 * (each proxy appends the address it saw), skipping trusted proxies; the first address that is
 * not a trusted proxy is the client. Everything to its left was supplied by the client and is
 * ignored. If the peer is not trusted, or the header is missing or malformed, the peer address
 * is the answer.
 *
 * <p>The peer and the header are read from the innermost (container) request, so wrappers such
 * as Spring's {@code ForwardedHeaderFilter}, which rewrites the remote address from the
 * left-most (spoofable) entry and hides the header, cannot change the result.
 *
 * <p>This relies on the outermost reverse proxy appending to or replacing
 * {@code X-Forwarded-For}; a trusted proxy that passes the header through untouched would let a
 * client choose its own address.
 */
@Component
public class ClientAddressResolver {

    static final String X_FORWARDED_FOR = "X-Forwarded-For";

    private static final Pattern DOTTED_QUAD = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    private final List<Cidr> trustedProxies;

    @Autowired
    public ClientAddressResolver(WaslaSecurityProperties properties) {
        this(properties.trustedProxies());
    }

    ClientAddressResolver(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies.stream()
                .map(String::trim)
                .filter(range -> !range.isEmpty())
                .map(Cidr::parse)
                .toList();
    }

    /** The client address to rate limit on, in canonical form when it is a valid IP address. */
    public String resolve(HttpServletRequest request) {
        HttpServletRequest original = unwrap(request);
        Enumeration<String> headers = original.getHeaders(X_FORWARDED_FOR);
        return resolve(original.getRemoteAddr(), headers == null ? List.of() : Collections.list(headers));
    }

    /** Whether the request's direct peer is a trusted proxy, so its forwarded headers may be believed. */
    public boolean isFromTrustedProxy(HttpServletRequest request) {
        InetAddress peer = parse(unwrap(request).getRemoteAddr());
        return peer != null && isTrusted(peer);
    }

    String resolve(String peerAddress, List<String> forwardedForHeaders) {
        InetAddress peer = parse(peerAddress);
        if (peer == null) {
            return peerAddress;
        }
        String peerCanonical = peer.getHostAddress();
        if (!isTrusted(peer)) {
            return peerCanonical;
        }
        List<String> hops = new ArrayList<>();
        for (String header : forwardedForHeaders) {
            for (String hop : header.split(",", -1)) {
                hops.add(hop);
            }
        }
        // The furthest hop known so far; stays the answer if every hop is a trusted proxy.
        String client = peerCanonical;
        for (int i = hops.size() - 1; i >= 0; i--) {
            InetAddress hop = parse(hops.get(i));
            if (hop == null) {
                // A trusted proxy wrote something unreadable: believe none of the header.
                return peerCanonical;
            }
            client = hop.getHostAddress();
            if (!isTrusted(hop)) {
                return client;
            }
        }
        return client;
    }

    private boolean isTrusted(InetAddress address) {
        for (Cidr range : trustedProxies) {
            if (range.contains(address)) {
                return true;
            }
        }
        return false;
    }

    private static HttpServletRequest unwrap(HttpServletRequest request) {
        ServletRequest current = request;
        while (current instanceof ServletRequestWrapper wrapper && wrapper.getRequest() != null) {
            current = wrapper.getRequest();
        }
        return current instanceof HttpServletRequest http ? http : request;
    }

    /**
     * Parses an IP literal (never a host name, so no DNS lookup). Accepts the forms proxies
     * write: {@code 1.2.3.4}, {@code 1.2.3.4:5678}, {@code 2001:db8::1}, {@code [2001:db8::1]}
     * and {@code [2001:db8::1]:5678}. Returns null for anything else.
     */
    static InetAddress parse(String value) {
        if (value == null) {
            return null;
        }
        String literal = value.trim();
        if (literal.startsWith("[")) {
            int close = literal.indexOf(']');
            if (close < 0 || !literal.substring(close + 1).matches("(:\\d{1,5})?")) {
                return null;
            }
            literal = literal.substring(1, close);
            if (literal.indexOf(':') < 0) {
                return null;
            }
        } else if (literal.indexOf('.') > 0 && literal.indexOf(':') == literal.lastIndexOf(':')
                && literal.matches(".*:\\d{1,5}")) {
            literal = literal.substring(0, literal.indexOf(':'));
        }
        if (literal.isEmpty() || literal.length() > 45 || literal.indexOf('%') >= 0) {
            return null;
        }
        if (literal.indexOf(':') < 0 && !DOTTED_QUAD.matcher(literal).matches()) {
            // The JDK also reads "10" or "1.2" as IPv4; a proxy never writes those.
            return null;
        }
        try {
            // IPv4-mapped IPv6 (::ffff:1.2.3.4) comes back as IPv4, so both spellings share a bucket.
            return InetAddress.ofLiteral(literal);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** An address range such as {@code 10.0.0.0/8} or {@code fc00::/7}; a bare address means that one address. */
    record Cidr(byte[] network, int prefixLength) {

        static Cidr parse(String range) {
            int slash = range.indexOf('/');
            InetAddress address = ClientAddressResolver.parseStrict(slash < 0 ? range : range.substring(0, slash));
            if (address == null) {
                throw new IllegalArgumentException("wasla.security.trusted-proxies: not an IP range: " + range);
            }
            byte[] bytes = address.getAddress();
            int prefix = bytes.length * 8;
            if (slash >= 0) {
                try {
                    prefix = Integer.parseInt(range.substring(slash + 1));
                } catch (NumberFormatException e) {
                    prefix = -1;
                }
                if (prefix < 0 || prefix > bytes.length * 8) {
                    throw new IllegalArgumentException("wasla.security.trusted-proxies: bad prefix length: " + range);
                }
            }
            return new Cidr(bytes, prefix);
        }

        boolean contains(InetAddress address) {
            byte[] bytes = address.getAddress();
            if (bytes.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (bytes[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (bytes[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }

    private static InetAddress parseStrict(String literal) {
        try {
            return InetAddress.ofLiteral(literal.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
