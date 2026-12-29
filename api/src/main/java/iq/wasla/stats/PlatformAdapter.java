package iq.wasla.stats;

import java.time.Instant;
import java.util.List;

import iq.wasla.profiles.Platform;

/**
 * IF-01: what Wasla needs of a platform, the same for each. An adapter speaks to one platform's
 * API and answers in these shapes; nothing else of the platform's answer is kept (IF-03).
 *
 * <p>A failure is one of two kinds: {@link TokenRefusedException} when the platform no longer
 * accepts the account's token (the account is then disconnected), and
 * {@link TemporaryPlatformException} for anything worth trying again (a rate limit, a timeout).
 */
public interface PlatformAdapter {

    Platform platform();

    /** The platform's sign-in page for this attempt; it sends the browser back to {@code redirectUri} with a code and the state. */
    String authorizeUrl(String state, String redirectUri);

    /** Swaps the code the platform sent back for tokens and says which platform account they are for. */
    Connection exchange(String code, String redirectUri);

    Tokens refresh(Tokens tokens);

    Reading fetch(Tokens tokens, String platformAccountId);

    /** One post of the account, by its address: its numbers, or that the account has no such post. */
    PostRead fetchPost(Tokens tokens, String platformAccountId, PostRef post);

    /** {@code refreshToken} and {@code expiresAt} are null when the platform gives none. */
    record Tokens(String accessToken, String refreshToken, Instant expiresAt) {

        @Override
        public String toString() {
            return "Tokens[expiresAt=" + expiresAt + "]";
        }
    }

    /** {@code platformAccountId} is the platform's own, stable id of the account; {@code handle} is what people see. */
    record Connection(Tokens tokens, String platformAccountId, String handle) {
    }

    record Post(long views, long likes, long comments) {
    }

    /** A country code (or "other") or an age band ("18-24", "25-34", "35-44", "45+") with its share in percent. */
    record AudienceShare(String label, double percent) {
    }

    /**
     * What a platform says of an account today. {@code posts}: the newest first, at most the last
     * 12 are used. The two audience lists are null when the platform does not share them.
     */
    record Reading(long followers, List<Post> posts, List<AudienceShare> audienceByCountry,
            List<AudienceShare> audienceByAge) {
    }

    /** {@code url}: the post's address as the creator gave it. {@code submittedAt}: when they gave it; a platform has no use for it. */
    record PostRef(String url, Instant submittedAt) {
    }

    sealed interface PostRead permits PostNumbers, PostNotFound {
    }

    /** {@code postedAt}: when the platform says the post went up. */
    record PostNumbers(long views, long likes, long comments, Instant postedAt) implements PostRead {
    }

    /** The account the tokens are for has no post at this address. */
    record PostNotFound() implements PostRead {
    }

    abstract sealed class PlatformException extends RuntimeException permits TokenRefusedException, TemporaryPlatformException {

        PlatformException(String message) {
            super(message);
        }
    }

    final class TokenRefusedException extends PlatformException {

        public TokenRefusedException(String message) {
            super(message);
        }
    }

    final class TemporaryPlatformException extends PlatformException {

        public TemporaryPlatformException(String message) {
            super(message);
        }
    }
}
