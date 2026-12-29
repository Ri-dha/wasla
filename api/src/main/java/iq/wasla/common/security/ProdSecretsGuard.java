package iq.wasla.common.security;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/**
 * Stops the prod profile from starting on a missing secret or on one of the development
 * defaults published in this repository (.env.example, application-dev.yml). With the dev JWT
 * secret anyone could sign an ADMIN access token, and with the dev token key anyone could read a
 * stored platform token (NFR-04). The fake platform adapter, whose numbers are made up, is
 * refused too.
 *
 * <p>Runs as a bean factory post-processor so it fails before the database is contacted.
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
class ProdSecretsGuard {

    static final String DEV_JWT_SECRET_PREFIX = "dev-only-";
    static final String DEV_OWNER_PASSWORD = "wasla_dev";
    static final String DEV_APP_PASSWORD = "wasla_app_dev";
    static final String DEV_S3_SECRET_KEY = "wasla_dev_secret";
    static final String DEV_TOKEN_KEY = "ZGV2LW9ubHktd2FzbGEtdG9rZW4ta2V5LTAwMDAwMDA=";

    @Bean
    static BeanFactoryPostProcessor rejectDevSecrets(Environment env) {
        return beanFactory -> {
            check(env.getProperty("wasla.security.jwt-secret"),
                    env.getProperty("spring.datasource.password"),
                    env.getProperty("spring.flyway.password"),
                    env.getProperty("wasla.storage.secret-key"));
            checkPlatforms(env.getProperty("wasla.stats.token-key"), env.getProperty("wasla.stats.fake-platforms"));
        };
    }

    /** NFR-04, THE-24: a real key for platform tokens, and no fake platform. */
    static void checkPlatforms(String tokenKey, String fakePlatforms) {
        if (isBlank(tokenKey) || tokenKey.strip().equals(DEV_TOKEN_KEY)) {
            throw new IllegalStateException("Refusing to start in the prod profile: WASLA_TOKEN_KEY"
                    + " must be set to a real secret, not left empty or at a development default");
        }
        if (!isBlank(fakePlatforms)) {
            throw new IllegalStateException("Refusing to start in the prod profile: WASLA_FAKE_PLATFORMS"
                    + " must be empty, the fake platform adapter is for development only");
        }
    }

    static void check(String jwtSecret, String appPassword, String ownerPassword, String s3SecretKey) {
        List<String> problems = new ArrayList<>();
        if (isBlank(jwtSecret) || jwtSecret.startsWith(DEV_JWT_SECRET_PREFIX)) {
            problems.add("WASLA_JWT_SECRET");
        }
        if (isBlank(appPassword) || appPassword.equals(DEV_APP_PASSWORD)) {
            problems.add("WASLA_DB_APP_PASSWORD");
        }
        if (isBlank(ownerPassword) || ownerPassword.equals(DEV_OWNER_PASSWORD)) {
            problems.add("WASLA_DB_OWNER_PASSWORD");
        }
        if (isBlank(s3SecretKey) || s3SecretKey.equals(DEV_S3_SECRET_KEY)) {
            problems.add("WASLA_S3_SECRET_KEY");
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Refusing to start in the prod profile: " + String.join(", ", problems)
                    + " must be set to a real secret, not left empty or at a development default");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
