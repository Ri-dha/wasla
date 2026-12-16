package iq.wasla.common.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** NFR-04: the prod profile never runs on a missing secret or a published development default. */
class ProdSecretsGuardTest {

    private static final String REAL_JWT = "k3Jq9vXz1LmN8pQrS5tUwYbD2fGhA7cE0iOxZ4yHn6M";
    private static final String REAL_S3 = "s3-secret-58q";

    @Test
    void realSecretsPass() {
        assertThatCode(() -> ProdSecretsGuard.check(REAL_JWT, "app-pw-91x", "owner-pw-47k", REAL_S3)).doesNotThrowAnyException();
    }

    @Test
    void devJwtSecretIsRejected() {
        assertThatThrownBy(() -> ProdSecretsGuard.check(
                "dev-only-jwt-secret-change-me-0123456789abcdef", "app-pw-91x", "owner-pw-47k", REAL_S3))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WASLA_JWT_SECRET")
                .hasMessageNotContaining("WASLA_DB_APP_PASSWORD");
    }

    @Test
    void devDatabasePasswordsAreRejected() {
        assertThatThrownBy(() -> ProdSecretsGuard.check(REAL_JWT, "wasla_app_dev", "wasla_dev", REAL_S3))
                .hasMessageContaining("WASLA_DB_APP_PASSWORD")
                .hasMessageContaining("WASLA_DB_OWNER_PASSWORD");
    }

    @Test
    void missingSecretsAreRejected() {
        assertThatThrownBy(() -> ProdSecretsGuard.check(null, "", " ", null))
                .hasMessageContaining("WASLA_JWT_SECRET")
                .hasMessageContaining("WASLA_DB_APP_PASSWORD")
                .hasMessageContaining("WASLA_DB_OWNER_PASSWORD")
                .hasMessageContaining("WASLA_S3_SECRET_KEY");
    }

    @Test
    void devS3SecretIsRejected() {
        assertThatThrownBy(() -> ProdSecretsGuard.check(REAL_JWT, "app-pw-91x", "owner-pw-47k", "wasla_dev_secret"))
                .hasMessageContaining("WASLA_S3_SECRET_KEY")
                .hasMessageNotContaining("WASLA_JWT_SECRET");
    }
}
