package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import iq.wasla.stats.TokenCipher.TokenCipherException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** NFR-04: platform tokens are encrypted at rest with a key from the environment (THE-24 ST-02). */
class TokenCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String OTHER_KEY = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());
    private static final String TOKEN = "IGQVJ-access-token-of-a-creator";

    @Test
    @DisplayName("NFR-04: a token comes back as it went in, and a missing one stays missing")
    void roundTrip() {
        TokenCipher cipher = new TokenCipher(KEY);

        assertThat(cipher.decrypt(cipher.encrypt(TOKEN))).isEqualTo(TOKEN);
        assertThat(cipher.decrypt(cipher.encrypt("رمز 🔑"))).isEqualTo("رمز 🔑");
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    @DisplayName("NFR-04: the stored value is not the token, and the same token is stored differently each time")
    void storedValueIsNotTheToken() {
        TokenCipher cipher = new TokenCipher(KEY);

        String first = cipher.encrypt(TOKEN);
        String second = cipher.encrypt(TOKEN);

        assertThat(first).startsWith("v1.").doesNotContain(TOKEN).doesNotContain("access-token");
        assertThat(new String(Base64.getDecoder().decode(first.substring(3)))).doesNotContain("access-token");
        assertThat(second).isNotEqualTo(first);
    }

    @Test
    @DisplayName("NFR-04: a wrong key, a changed value and a value that was never encrypted all fail to decrypt")
    void wrongKeyFails() {
        String stored = new TokenCipher(KEY).encrypt(TOKEN);
        TokenCipher other = new TokenCipher(OTHER_KEY);
        char last = stored.charAt(stored.length() - 2);
        String changed = stored.substring(0, stored.length() - 2) + (last == 'A' ? 'B' : 'A') + stored.charAt(stored.length() - 1);

        assertThatThrownBy(() -> other.decrypt(stored)).isInstanceOf(TokenCipherException.class)
                .hasMessageNotContaining(TOKEN);
        assertThatThrownBy(() -> new TokenCipher(KEY).decrypt(changed)).isInstanceOf(TokenCipherException.class);
        assertThatThrownBy(() -> new TokenCipher(KEY).decrypt(TOKEN)).isInstanceOf(TokenCipherException.class);
    }

    @Test
    @DisplayName("NFR-04: a key that is missing, not base64 or not 32 bytes is refused at start-up")
    void badKeyIsRefused() {
        for (String key : new String[] {null, "", "not base64 !", Base64.getEncoder().encodeToString("too short".getBytes())}) {
            assertThatThrownBy(() -> new TokenCipher(key)).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("WASLA_TOKEN_KEY");
        }
    }
}
