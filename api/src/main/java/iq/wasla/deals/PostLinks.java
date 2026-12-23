package iq.wasla.deals;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import iq.wasla.profiles.Platform;

/** FR-20: a post link is https and on the deliverable's own platform, with or without www. or m. */
final class PostLinks {

    static final int MAX_LENGTH = 2000;

    private static final Map<Platform, Set<String>> HOSTS = Map.of(
            Platform.INSTAGRAM, Set.of("instagram.com"),
            Platform.TIKTOK, Set.of("tiktok.com"),
            Platform.YOUTUBE, Set.of("youtube.com", "youtu.be"));

    private PostLinks() {
    }

    /** The link as it is stored, or empty when it is not a link to a post on {@code platform}. */
    static Optional<String> check(String value, Platform platform) {
        String link = value == null ? "" : value.strip();
        if (link.isEmpty() || link.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(link);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getPort() != -1) {
            return Optional.empty();
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.startsWith("www.")) {
            host = host.substring(4);
        } else if (host.startsWith("m.")) {
            host = host.substring(2);
        }
        return HOSTS.get(platform).contains(host) ? Optional.of(link) : Optional.empty();
    }
}
