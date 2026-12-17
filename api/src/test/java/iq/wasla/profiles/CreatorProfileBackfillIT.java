package iq.wasla.profiles;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import iq.wasla.IntegrationTest;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** FR-05: V008 gives every creator who signed up before profiles existed a profile and a unique handle. */
class CreatorProfileBackfillIT extends IntegrationTest {

    @Value("${spring.datasource.url}")
    String url;

    @Value("${spring.flyway.user}")
    String owner;

    @Value("${spring.flyway.password}")
    String ownerPassword;

    @Test
    @DisplayName("FR-05: the migration creates a profile for each existing creator, none for a brand or an admin")
    void existingCreatorsGetAProfile() {
        String database = "backfill_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(new DriverManagerDataSource(url, owner, ownerPassword)).execute("create database " + database);
        DataSource dataSource = new DriverManagerDataSource(
                url.replaceFirst("/[^/?]+(\\?.*)?$", "/" + database), owner, ownerPassword);
        JdbcTemplate db = new JdbcTemplate(dataSource);

        flyway(dataSource, "7").migrate();
        String insert = "insert into users (email, role, display_name, created_at) values (?, ?, ?, now() + ? * interval '1 second')";
        db.update(insert, "a@example.com", "CREATOR", "Ali Eats", 1);
        db.update(insert, "b@example.com", "CREATOR", "ali eats!", 2);
        db.update(insert, "c@example.com", "CREATOR", "علي كريم", 3);
        db.update(insert, "d@example.com", "CREATOR", "سارة", 4);
        db.update(insert, "e@example.com", "CREATOR", "Search", 5);
        db.update(insert, "f@example.com", "BRAND", "Noor Skincare", 6);
        db.update("insert into users (email, role, display_name, review_status) values ('g@example.com', 'ADMIN', 'Admin', 'APPROVED')");

        flyway(dataSource, "8").migrate();

        List<Map<String, Object>> rows = db.queryForList("""
                select u.email, p.display_name, p.public_handle, p.public_profile_enabled, p.country
                from creator_profiles p join users u on u.id = p.user_id order by u.email
                """);
        assertThat(rows).extracting(r -> r.get("email") + " " + r.get("display_name") + " " + r.get("public_handle"))
                .containsExactly("a@example.com Ali Eats ali-eats", "b@example.com ali eats! ali-eats-2",
                        "c@example.com علي كريم creator", "d@example.com سارة creator-2", "e@example.com Search search-2");
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.get("public_profile_enabled")).isEqualTo(true);
            assertThat(r.get("country")).isEqualTo("IQ");
        });
    }

    private static Flyway flyway(DataSource dataSource, String target) {
        return Flyway.configure().dataSource(dataSource).placeholders(Map.of("app_role", "wasla_app"))
                .target(target + "?").load();
    }
}
