package iq.wasla;

import java.time.Duration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Boots the whole API against a real PostgreSQL 16 started by Testcontainers, with the same
 * role set-up as Docker Compose: Flyway migrates as the owner, the API connects as wasla_app.
 * Objects go to a real SeaweedFS started with the same entrypoint as Compose.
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

    static final String S3_ACCESS_KEY = "wasla_test";
    static final String S3_SECRET_KEY = "wasla_test_secret";

    static final GenericContainer<?> SEAWEEDFS = new GenericContainer<>("chrislusf/seaweedfs:3.97")
            .withEnv("S3_ACCESS_KEY", S3_ACCESS_KEY)
            .withEnv("S3_SECRET_KEY", S3_SECRET_KEY)
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../infra/seaweedfs/entrypoint.sh", 0755), "/entrypoint-wasla.sh")
            .withCreateContainerCmdModifier(cmd -> cmd.withEntrypoint("/bin/sh", "/entrypoint-wasla.sh"))
            .withExposedPorts(8333)
            .waitingFor(Wait.forLogMessage(".*Start Seaweed S3 API Server.*", 1)
                    .withStartupTimeout(Duration.ofMinutes(3)));

    static {
        POSTGRES.start();
        SEAWEEDFS.start();
    }

    protected static void asOwner(String sql) {
        try (var connection = POSTGRES.createConnection(""); var statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    protected static String storageEndpoint() {
        return "http://" + SEAWEEDFS.getHost() + ":" + SEAWEEDFS.getMappedPort(8333);
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "wasla_app");
        registry.add("spring.datasource.password", () -> "wasla_app_test");
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("wasla.storage.endpoint", IntegrationTest::storageEndpoint);
        registry.add("wasla.storage.access-key", () -> S3_ACCESS_KEY);
        registry.add("wasla.storage.secret-key", () -> S3_SECRET_KEY);
    }
}
