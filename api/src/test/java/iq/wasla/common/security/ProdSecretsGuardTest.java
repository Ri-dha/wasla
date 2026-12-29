package iq.wasla.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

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

    private static final String REAL_TOKEN_KEY = "q0dW3m8xk1b0Jm0H6kq1X7bq3m2tY8c5q9d1Zr4s6uA=";

    @Test
    void realTokenKeyAndNoFakePlatformPass() {
        assertThatCode(() -> ProdSecretsGuard.checkPlatforms(REAL_TOKEN_KEY, "")).doesNotThrowAnyException();
        assertThatCode(() -> ProdSecretsGuard.checkPlatforms(REAL_TOKEN_KEY, null)).doesNotThrowAnyException();
    }

    @Test
    void devOrMissingTokenKeyIsRejected() {
        for (String key : new String[] {ProdSecretsGuard.DEV_TOKEN_KEY, null, "", " "}) {
            assertThatThrownBy(() -> ProdSecretsGuard.checkPlatforms(key, ""))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("WASLA_TOKEN_KEY");
        }
    }

    @Test
    void fakePlatformIsRejected() {
        assertThatThrownBy(() -> ProdSecretsGuard.checkPlatforms(REAL_TOKEN_KEY, "instagram,youtube,tiktok"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WASLA_FAKE_PLATFORMS");
    }

    private static ApplicationContextRunner prod(String tokenKey, String fakePlatforms) {
        return new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
                .withUserConfiguration(ProdSecretsGuard.class)
                .withPropertyValues("wasla.security.jwt-secret=" + REAL_JWT, "spring.datasource.password=app-pw-91x",
                        "spring.flyway.password=owner-pw-47k", "wasla.storage.secret-key=" + REAL_S3,
                        "wasla.stats.token-key=" + tokenKey, "wasla.stats.fake-platforms=" + fakePlatforms);
    }

    @Test
    @DisplayName("NFR-04, FR-28: the prod profile starts with a real token key and no fake platform, and refuses the dev key or the fake adapter")
    void prodProfileRefusesTheDevKeyAndTheFakeAdapter() {
        prod(REAL_TOKEN_KEY, "").run(context -> assertThat(context).hasNotFailed());
        prod(ProdSecretsGuard.DEV_TOKEN_KEY, "").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasMessageContaining("WASLA_TOKEN_KEY");
        });
        prod(REAL_TOKEN_KEY, "instagram").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasMessageContaining("WASLA_FAKE_PLATFORMS");
        });
    }

    @Test
    @DisplayName("NFR-04: the dev default of the token key is the one the dev profile and .env.example publish")
    void devTokenKeyIsThePublishedOne() throws Exception {
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/application-dev.yml")))
                .contains("${WASLA_TOKEN_KEY:" + ProdSecretsGuard.DEV_TOKEN_KEY + "}");
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("../.env.example")))
                .contains("WASLA_TOKEN_KEY=" + ProdSecretsGuard.DEV_TOKEN_KEY);
    }
}
