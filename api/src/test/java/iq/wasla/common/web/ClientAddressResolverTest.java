package iq.wasla.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import jakarta.servlet.http.HttpServletRequestWrapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;

/** NFR-05: the address used for per-IP rate limits cannot be chosen by the client. */
class ClientAddressResolverTest {

    private static final List<String> PROD_DEFAULTS = List.of(
            "127.0.0.0/8", "::1/128", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "fc00::/7");

    private final ClientAddressResolver resolver = new ClientAddressResolver(PROD_DEFAULTS);

    @Test
    @DisplayName("NFR-05: an untrusted peer's X-Forwarded-For is ignored")
    void untrustedPeerWithSpoofedHeaderIsIgnored() {
        assertThat(resolver.resolve("203.0.113.7", List.of("198.51.100.1"))).isEqualTo("203.0.113.7");
        assertThat(resolver.resolve("203.0.113.7", List.of("10.0.0.1, 127.0.0.1"))).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("NFR-05: with no trusted proxies configured the peer address always wins")
    void emptyTrustedListNeverReadsTheHeader() {
        ClientAddressResolver none = new ClientAddressResolver(List.of());
        assertThat(none.resolve("10.0.0.5", List.of("198.51.100.1"))).isEqualTo("10.0.0.5");
        assertThat(none.resolve("127.0.0.1", List.of("198.51.100.1"))).isEqualTo("127.0.0.1");
    }

    @Test
    @DisplayName("NFR-05: a trusted peer's chain gives the first address that is not a trusted proxy, from the right")
    void trustedPeerWithChainPicksTheClient() {
        // browser 198.51.100.23 -> reverse proxy 172.18.0.2 -> Next.js 172.18.0.5 (the peer) -> API
        assertThat(resolver.resolve("172.18.0.5", List.of("198.51.100.23, 172.18.0.2"))).isEqualTo("198.51.100.23");
        assertThat(resolver.resolve("172.18.0.5", List.of("198.51.100.23"))).isEqualTo("198.51.100.23");
        // The same chain split over two header lines.
        assertThat(resolver.resolve("172.18.0.5", List.of("198.51.100.23", "172.18.0.2"))).isEqualTo("198.51.100.23");
    }

    @Test
    @DisplayName("NFR-05: entries the client put on the left of the chain are ignored")
    void multipleSpoofedLeftMostEntriesAreIgnored() {
        assertThat(resolver.resolve("172.18.0.5", List.of("1.1.1.1, 10.0.0.1, 8.8.8.8, 198.51.100.23, 172.18.0.2")))
                .isEqualTo("198.51.100.23");
        // Garbage on the left does not matter either: the walk stops before it.
        assertThat(resolver.resolve("172.18.0.5", List.of("not-an-ip, <script>, 198.51.100.23, 172.18.0.2")))
                .isEqualTo("198.51.100.23");
    }

    @Test
    @DisplayName("NFR-05: a chain of only trusted proxies gives the furthest one")
    void chainOfOnlyTrustedProxiesGivesTheFurthest() {
        assertThat(resolver.resolve("172.18.0.5", List.of("10.1.2.3, 172.18.0.2"))).isEqualTo("10.1.2.3");
    }

    @Test
    @DisplayName("NFR-05: IPv6 peers, clients and ranges")
    void ipv6() {
        // Trusted IPv6 peers (loopback, unique local) and an IPv6 client.
        assertThat(resolver.resolve("::1", List.of("2001:db8::17, fd00::2"))).isEqualTo("2001:db8:0:0:0:0:0:17");
        assertThat(resolver.resolve("0:0:0:0:0:0:0:1", List.of("[2001:db8::17]:51234"))).isEqualTo("2001:db8:0:0:0:0:0:17");
        // An untrusted IPv6 peer cannot spoof; different spellings of one address share a bucket.
        assertThat(resolver.resolve("2001:db8::99", List.of("198.51.100.1"))).isEqualTo("2001:db8:0:0:0:0:0:99");
        assertThat(resolver.resolve("2001:0db8:0000::0099", List.of())).isEqualTo("2001:db8:0:0:0:0:0:99");
        // fe80::/10 is outside fc00::/7.
        assertThat(resolver.resolve("fe80::1", List.of("198.51.100.1"))).isEqualTo("fe80:0:0:0:0:0:0:1");
        // An IPv4-mapped peer is treated as the IPv4 address it is.
        assertThat(resolver.resolve("::ffff:172.18.0.5", List.of("198.51.100.23"))).isEqualTo("198.51.100.23");
        assertThat(resolver.resolve("::ffff:203.0.113.7", List.of("198.51.100.23"))).isEqualTo("203.0.113.7");
    }

    @Test
    @DisplayName("NFR-05: a malformed header falls back to the peer")
    void malformedHeaderFallsBackToThePeer() {
        for (String header : List.of("", " ", ",", "garbage", "198.51.100.23,", "198.51.100.23, unknown",
                "999.1.1.1", "example.com", "198.51.100.23, 10", "2001:db8::1%eth0", "[198.51.100.23]",
                "198.51.100.23, _hidden")) {
            assertThat(resolver.resolve("172.18.0.5", List.of(header))).as("header '%s'", header).isEqualTo("172.18.0.5");
        }
        assertThat(resolver.resolve("172.18.0.5", List.of())).isEqualTo("172.18.0.5");
    }

    @Test
    @DisplayName("NFR-05: a port after the address is dropped")
    void portIsDropped() {
        assertThat(resolver.resolve("172.18.0.5", List.of("198.51.100.23:44321"))).isEqualTo("198.51.100.23");
    }

    @Test
    @DisplayName("NFR-05: an unreadable peer address is returned as it is and never trusted")
    void unreadablePeerIsNeverTrusted() {
        assertThat(resolver.resolve("unknown", List.of("198.51.100.1"))).isEqualTo("unknown");
        assertThat(resolver.resolve(null, List.of("198.51.100.1"))).isNull();
    }

    @Test
    @DisplayName("NFR-05: range edges and bare addresses")
    void rangeEdges() {
        assertThat(resolver.resolve("172.15.255.255", List.of("198.51.100.1"))).isEqualTo("172.15.255.255");
        assertThat(resolver.resolve("172.16.0.0", List.of("198.51.100.1"))).isEqualTo("198.51.100.1");
        assertThat(resolver.resolve("172.31.255.255", List.of("198.51.100.1"))).isEqualTo("198.51.100.1");
        assertThat(resolver.resolve("172.32.0.0", List.of("198.51.100.1"))).isEqualTo("172.32.0.0");

        ClientAddressResolver single = new ClientAddressResolver(List.of(" 192.0.2.10 ", ""));
        assertThat(single.resolve("192.0.2.10", List.of("198.51.100.1"))).isEqualTo("198.51.100.1");
        assertThat(single.resolve("192.0.2.11", List.of("198.51.100.1"))).isEqualTo("192.0.2.11");
    }

    @Test
    void badRangeFailsAtStartup() {
        for (String range : List.of("10.0.0.0/33", "fc00::/129", "10.0.0.0/x", "proxy.internal", "10.0.0.0/-1")) {
            assertThatThrownBy(() -> new ClientAddressResolver(List.of(range)))
                    .as(range)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("trusted-proxies");
        }
    }

    @Test
    @DisplayName("NFR-05: the peer is read from the container's request, under any wrapper that rewrote it")
    void readsThePeerUnderRequestWrappers() {
        MockHttpServletRequest raw = new MockHttpServletRequest();
        raw.setRemoteAddr("203.0.113.7");
        raw.addHeader("X-Forwarded-For", "198.51.100.1");
        HttpServletRequestWrapper rewritten = new HttpServletRequestWrapper(raw) {
            @Override
            public String getRemoteAddr() {
                return "198.51.100.1";
            }
        };

        assertThat(resolver.resolve(rewritten)).isEqualTo("203.0.113.7");
        assertThat(resolver.isFromTrustedProxy(rewritten)).isFalse();
    }

    @Test
    @DisplayName("NFR-05: Spring's ForwardedHeaderFilter, which takes the left-most entry, does not defeat the resolver")
    void springForwardedHeaderFilterDoesNotDefeatTheResolver() throws Exception {
        MockHttpServletRequest raw = new MockHttpServletRequest();
        raw.setRemoteAddr("172.18.0.5");
        raw.addHeader("X-Forwarded-For", "1.1.1.1, 198.51.100.23, 172.18.0.2");
        MockFilterChain chain = new MockFilterChain();
        new ForwardedHeaderFilter().doFilter(raw, new MockHttpServletResponse(), chain);

        var seenByTheApp = (jakarta.servlet.http.HttpServletRequest) chain.getRequest();
        assertThat(seenByTheApp.getHeader("X-Forwarded-For")).isNull();
        assertThat(resolver.resolve(seenByTheApp)).isEqualTo("198.51.100.23");
    }
}
