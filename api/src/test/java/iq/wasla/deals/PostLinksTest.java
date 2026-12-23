package iq.wasla.deals;

import static org.assertj.core.api.Assertions.assertThat;

import iq.wasla.profiles.Platform;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** FR-20: a post link is https and on the deliverable's platform. */
class PostLinksTest {

    @Test
    @DisplayName("FR-20: each platform takes its own domain, with or without www. or m., and youtu.be for YouTube")
    void acceptsThePlatformsOwnLinks() {
        for (String link : new String[] {"https://instagram.com/reel/abc", "https://www.instagram.com/p/abc/?igsh=1",
                "https://m.instagram.com/reel/abc", "  HTTPS://WWW.Instagram.com/reel/abc "}) {
            assertThat(PostLinks.check(link, Platform.INSTAGRAM)).as(link).contains(link.strip());
        }
        assertThat(PostLinks.check("https://www.tiktok.com/@noor/video/1", Platform.TIKTOK)).isPresent();
        assertThat(PostLinks.check("https://m.tiktok.com/v/1", Platform.TIKTOK)).isPresent();
        assertThat(PostLinks.check("https://youtu.be/abc", Platform.YOUTUBE)).isPresent();
        assertThat(PostLinks.check("https://m.youtube.com/watch?v=abc", Platform.YOUTUBE)).isPresent();
    }

    @Test
    @DisplayName("FR-20: http, another platform's link, a look-alike host, a link with a user or a port, and no link are refused")
    void refusesEverythingElse() {
        for (String link : new String[] {null, "", "   ", "instagram.com/reel/abc", "http://instagram.com/reel/abc",
                "https://tiktok.com/@noor/video/1", "https://instagram.com.evil.example/reel", "https://notinstagram.com/reel",
                "https://evil.example/instagram.com", "https://instagram.com@evil.example/reel", "https://instagram.com:8443/reel",
                "https://cdn.instagram.com/reel", "ftp://instagram.com/reel", "https://instagram.com/a b",
                "https://instagram.com/" + "a".repeat(PostLinks.MAX_LENGTH)}) {
            assertThat(PostLinks.check(link, Platform.INSTAGRAM)).as(String.valueOf(link)).isEmpty();
        }
        assertThat(PostLinks.check("https://youtu.be/abc", Platform.TIKTOK)).isEmpty();
        assertThat(PostLinks.check("https://www.instagram.com/reel/abc", Platform.YOUTUBE)).isEmpty();
    }
}
