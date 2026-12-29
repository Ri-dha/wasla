package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** NFR-03, FR-03: row-level security on post_stats (V039). */
class PostStatsRlsIT extends StatsIntegrationTest {

    private static final String INSERT = """
            insert into post_stats (deliverable_id, day, views, likes, comments, posted_at, read_at)
            values (?::uuid, ?::date, 1000, 80, 10, now(), now())
            """;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("FR-03, NFR-03: a post's numbers are read by the two sides of its deal and admins, and by no other brand or creator")
    void onlyTheDealsSidesAndAdminsRead() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account otherBrand = approved("BRAND", "Other Brand");
        Account otherCreator = approved("CREATOR", "Sara Travels");
        Account admin = admin("Huda Admin");
        String post = postWithNumbers(brand, creator);

        for (String[] reader : new String[][] {{brand.id(), "BRAND"}, {creator.id(), "CREATOR"}, {admin.id(), "ADMIN"}}) {
            signInAs(reader[0], reader[1]);
            assertThat(views(post)).as(reader[1]).containsExactly(1000L);
        }
        for (String[] stranger : new String[][] {{otherBrand.id(), "BRAND"}, {otherCreator.id(), "CREATOR"}}) {
            signInAs(stranger[0], stranger[1]);
            assertThat(views(post)).as("another %s", stranger[1]).isEmpty();
            assertThat(changed("select count(*) from post_stats")).isZero();
        }
        SecurityContextHolder.clearContext();
        assertThat(views(post)).isEmpty();
    }

    @Test
    @DisplayName("NFR-03: neither side of the deal, nor an admin, writes, changes or removes a post's numbers")
    void onlySystemWrites() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        Account admin = admin("Huda Admin");
        String post = postWithNumbers(brand, creator);

        for (String[] user : new String[][] {{brand.id(), "BRAND"}, {creator.id(), "CREATOR"}, {admin.id(), "ADMIN"}}) {
            signInAs(user[0], user[1]);
            assertThatThrownBy(() -> changed(INSERT, post, "2027-01-02"))
                    .as(user[1]).rootCause().hasMessageContaining("row-level security");
            assertThat(changed("update post_stats set views = 999999 where deliverable_id = ?::uuid", post)).isZero();
            assertThat(changed("delete from post_stats where deliverable_id = ?::uuid", post)).isZero();
        }
        SecurityContextHolder.clearContext();
        assertThat(RlsContext.asSystem(tx, () -> views(post))).containsExactly(1000L);
    }

    @Test
    @DisplayName("IF-03: a row holds either the three numbers with the day the post went up, or the reason there are none")
    void numbersOrReason() throws Exception {
        Account brand = approved("BRAND", "Zain Cafe");
        Account creator = approved("CREATOR", "Ali Eats");
        String post = postWithNumbers(brand, creator);

        assertThatThrownBy(() -> asSystem("insert into post_stats (deliverable_id, day, views, read_at) values (?::uuid, '2027-01-03', 5, now())", post))
                .rootCause().hasMessageContaining("post_stats_numbers_or_reason");
        assertThatThrownBy(() -> asSystem("insert into post_stats (deliverable_id, day, unavailable, read_at) values (?::uuid, '2027-01-03', 'PRIVATE', now())", post))
                .rootCause().hasMessageContaining("post_stats_unavailable_check");
        assertThatThrownBy(() -> asSystem(INSERT, post, "2027-01-01")).rootCause().hasMessageContaining("post_stats_deliverable_day_key");
    }

    /** An approved post of a deal between the two, with one row of numbers. */
    private String postWithNumbers(Account brand, Account creator) throws Exception {
        String dealId = activeDeal(brand, creator);
        deliver(brand, creator, dealId);
        String post = deliverable(dealId, 1);
        asSystem("delete from post_stats where deliverable_id = ?::uuid", post);
        asSystem(INSERT, post, "2027-01-01");
        return post;
    }

    private List<Long> views(String deliverableId) {
        return tx.execute(s -> jdbc.queryForList("select views from post_stats where deliverable_id = ?::uuid", Long.class, deliverableId));
    }

    /** Rows changed by a statement run as the signed-in user, or the count a select answers with. */
    private int changed(String sql, Object... args) {
        Integer rows = tx.execute(s -> sql.startsWith("select") ? jdbc.queryForObject(sql, Integer.class, args)
                : Integer.valueOf(jdbc.update(sql, args)));
        return rows;
    }

    private static void signInAs(String userId, String role) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(userId)
                .claim("role", role)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
