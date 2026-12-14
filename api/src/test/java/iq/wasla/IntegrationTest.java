package iq.wasla;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Boots the whole API against a real PostgreSQL 16 started by Testcontainers, with the same
 * role set-up as Docker Compose: Flyway migrates as the owner, the API connects as wasla_app.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class IntegrationTest {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("wasla")
            .withUsername("wasla")
            .withPassword("wasla_test")
            .withEnv("APP_DB_USER", "wasla_app")
            .withEnv("APP_DB_PASSWORD", "wasla_app_test")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../infra/postgres/init/01-app-role.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-app-role.sh");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "wasla_app");
        registry.add("spring.datasource.password", () -> "wasla_app_test");
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
    }
}
