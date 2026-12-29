package iq.wasla.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.accounts.UiLocale;
import iq.wasla.accounts.User;
import iq.wasla.accounts.UserRepository;
import iq.wasla.accounts.UserRole;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NFR-03, NFR-04, FR-03: row-level security on social_accounts (V034), social_account_tokens
 * (V035), stats_snapshots (V036) and social_connect_states (V037), and the guard on a creator's
 * verified mark (V038).
 */
class SocialAccountRlsIT extends IntegrationTest {

    private static final String INSERT_ACCOUNT = """
            insert into social_accounts (creator_profile_id, platform, platform_account_id, handle, connected_at)
            values (?, ?, ?, '@rls', now())
            """;
    private static final String INSERT_SNAPSHOT = """
            insert into stats_snapshots (account_id, day, followers, posts_counted, avg_views, avg_likes, avg_comments,
                engagement_rate, taken_at)
            values (?, ?::date, 1000, 12, 500, 40, 5, 4.5, now())
            """;
    private static final String INSERT_TOKENS =
            "insert into social_account_tokens (account_id, access_token, refresh_token) values (?, 'v1.sealed', 'v1.sealed')";

    @Autowired
    UserRepository users;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    User owner;
    User otherCreator;
    User brand;
    User admin;
    UUID profileId;
    UUID otherProfileId;
    UUID accountId;
    UUID othersAccountId;

    @BeforeEach
    void connectAccounts() {
        owner = newUser(UserRole.CREATOR);
        otherCreator = newUser(UserRole.CREATOR);
        brand = newUser(UserRole.BRAND);
        admin = newUser(UserRole.ADMIN);
        profileId = newProfile(owner);
        otherProfileId = newProfile(otherCreator);
        accountId = newAccount(profileId, "INSTAGRAM");
        othersAccountId = newAccount(otherProfileId, "INSTAGRAM");
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("NFR-04: no role reads a token: not the account's own creator, not an admin, not a brand, not a request with no user")
    void nobodyButSystemReadsAToken() {
        assertThat(RlsContext.asSystem(tx, () -> tokens("where account_id = ?", accountId))).hasSize(1);

        for (User user : new User[] {owner, admin, brand, otherCreator}) {
            signInAs(user);
            assertThat(tokens("")).as("%s reads no token row", user.getRole()).isEmpty();
            assertThat(tokens("where account_id = ?", accountId)).isEmpty();
            assertThat(read(() -> jdbc.queryForObject("select count(*) from social_account_tokens", Integer.class))).isZero();
            // Nor through the account they may read.
            assertThat(read(() -> jdbc.queryForList("""
                    select t.access_token from social_accounts a join social_account_tokens t on t.account_id = a.id
                    where a.id = ?
                    """, String.class, accountId))).isEmpty();
        }
        SecurityContextHolder.clearContext();
        assertThat(tokens("")).isEmpty();
    }

    @Test
    @DisplayName("NFR-04: no role writes, changes or removes a token")
    void nobodyButSystemWritesAToken() {
        UUID bare = newBareAccount(profileId, "TIKTOK");
        for (User user : new User[] {owner, admin, brand}) {
            signInAs(user);
            assertThatThrownBy(() -> update(INSERT_TOKENS, bare)).rootCause().hasMessageContaining("row-level security");
            assertThat(update("update social_account_tokens set access_token = 'x' where account_id = ?", accountId)).isZero();
            assertThat(update("delete from social_account_tokens where account_id = ?", accountId)).isZero();
        }
        assertThat(RlsContext.asSystem(tx, () -> tokens("where account_id = ?", accountId))).containsExactly("v1.sealed");
    }

    @Test
    @DisplayName("NFR-03: a creator reads their own accounts and removes one, which takes its tokens and snapshots along")
    void ownerReadsAndRemoves() {
        signInAs(owner);

        assertThat(accounts()).containsExactly(accountId);
        assertThat(snapshots(accountId)).isOne();
        assertThat(update("delete from social_accounts where id = ?", accountId)).isOne();

        assertThat(RlsContext.asSystem(tx, () -> tokens("where account_id = ?", accountId))).isEmpty();
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select count(*) from stats_snapshots where account_id = ?", Integer.class, accountId))).isZero();
    }

    @Test
    @DisplayName("NFR-03: a creator cannot add an account, nor change one: only system code does, so nobody gives themselves a platform's numbers")
    void ownerCannotAddOrChange() {
        signInAs(owner);

        assertThatThrownBy(() -> update(INSERT_ACCOUNT, profileId, "TIKTOK", "rls-" + UUID.randomUUID()))
                .rootCause().hasMessageContaining("row-level security");
        assertThat(update("update social_accounts set followers = 9000000, status = 'CONNECTED' where id = ?", accountId)).isZero();
        assertThat(update("update social_accounts set creator_profile_id = ? where id = ?", profileId, othersAccountId)).isZero();
    }

    @Test
    @DisplayName("NFR-03: a creator changes only their own accounts: another creator's cannot be removed, by them, a brand or an admin")
    void othersCannotRemove() {
        setAccount(owner, "APPROVED", "ACTIVE");
        for (User user : new User[] {otherCreator, brand, admin}) {
            signInAs(user);
            assertThat(update("delete from social_accounts where id = ?", accountId)).as("%s", user.getRole()).isZero();
            assertThat(update("update social_accounts set handle = '@mine' where id = ?", accountId)).isZero();
        }
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select handle from social_accounts where id = ?", String.class, accountId))).isEqualTo("@rls");
    }

    @Test
    @DisplayName("FR-03: others read an account and its snapshots only while its creator's profile is readable; an admin always")
    void readableWithTheProfile() {
        signInAs(brand);
        assertThat(accounts()).doesNotContain(accountId);
        assertThat(snapshots(accountId)).isZero();

        setAccount(owner, "APPROVED", "ACTIVE");
        assertThat(accounts()).contains(accountId).doesNotContain(othersAccountId);
        assertThat(snapshots(accountId)).isOne();

        setAccount(owner, "APPROVED", "SUSPENDED");
        assertThat(accounts()).doesNotContain(accountId);
        assertThat(snapshots(accountId)).isZero();

        signInAs(admin);
        assertThat(accounts()).contains(accountId, othersAccountId);
        assertThat(snapshots(accountId)).isOne();

        setAccount(owner, "APPROVED", "ACTIVE");
        SecurityContextHolder.clearContext();
        assertThat(accounts()).isEmpty();
        assertThat(snapshots(accountId)).isZero();
    }

    @Test
    @DisplayName("NFR-03: no user writes, changes or removes a snapshot, not even of their own account")
    void snapshotsAreWrittenBySystemOnly() {
        for (User user : new User[] {owner, admin, brand}) {
            signInAs(user);
            assertThatThrownBy(() -> update(INSERT_SNAPSHOT, accountId, "2027-01-02"))
                    .rootCause().hasMessageContaining("row-level security");
            assertThat(update("update stats_snapshots set followers = 9000000 where account_id = ?", accountId)).isZero();
            assertThat(update("delete from stats_snapshots where account_id = ?", accountId)).isZero();
        }
        assertThat(RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select followers from stats_snapshots where account_id = ?", Long.class, accountId))).isEqualTo(1000);
    }

    @Test
    @DisplayName("NFR-03: one snapshot per account and day, one account per platform for a creator, one creator per platform account")
    void constraints() {
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(INSERT_SNAPSHOT, accountId, "2027-01-01")))
                .rootCause().hasMessageContaining("stats_snapshots_account_day_key");
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(INSERT_ACCOUNT, profileId, "INSTAGRAM", "another")))
                .rootCause().hasMessageContaining("social_accounts_creator_platform_key");
        String taken = RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "select platform_account_id from social_accounts where id = ?", String.class, othersAccountId));
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(
                "update social_accounts set platform_account_id = ? where id = ?", taken, accountId)))
                .rootCause().hasMessageContaining("social_accounts_platform_account_key");
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(INSERT_ACCOUNT, profileId, "FACEBOOK", "x")))
                .rootCause().hasMessageContaining("social_accounts_platform_check");
    }

    @Test
    @DisplayName("NFR-03: the state of a sign-in in progress is read and written by system code only")
    void connectStatesAreSystemOnly() {
        RlsContext.asSystem(tx, () -> jdbc.update("""
                insert into social_connect_states (state_hash, user_id, platform, expires_at)
                values (?, ?, 'INSTAGRAM', now() + interval '10 minutes')
                """, "hash-" + UUID.randomUUID(), owner.getId()));

        for (User user : new User[] {owner, admin}) {
            signInAs(user);
            assertThat(read(() -> jdbc.queryForObject("select count(*) from social_connect_states", Integer.class))).isZero();
            assertThatThrownBy(() -> update("""
                    insert into social_connect_states (state_hash, user_id, platform, expires_at)
                    values (?, ?, 'INSTAGRAM', now() + interval '10 minutes')
                    """, "hash-" + UUID.randomUUID(), user.getId())).rootCause().hasMessageContaining("row-level security");
            assertThat(update("update social_connect_states set used_at = null where user_id = ?", owner.getId())).isZero();
        }
    }

    @Test
    @DisplayName("FR-07, NFR-03: a creator edits their profile but cannot set their own verified mark or stats; system code can")
    void verifiedMarkIsSetBySystemOnly() {
        signInAs(owner);
        assertThat(update("update creator_profiles set bio = 'Food in Baghdad' where id = ?", profileId)).isOne();
        for (String change : List.of("verified = true", "top_followers = 9000000", "top_engagement = 99.9")) {
            assertThatThrownBy(() -> update("update creator_profiles set " + change + " where id = ?", profileId))
                    .rootCause().hasMessageContaining("only the system sets a creator's verified mark and stats");
        }
        assertThatThrownBy(() -> update("select app.social_account_disconnected(?)", accountId))
                .rootCause().hasMessageContaining("only system code");

        RlsContext.asSystem(tx, () -> jdbc.update("update creator_profiles set verified = true where id = ?", profileId));
        assertThat(read(() -> jdbc.queryForObject("select verified from creator_profiles where id = ?", Boolean.class, profileId)))
                .isTrue();
    }

    private <T> T read(java.util.function.Supplier<T> query) {
        return tx.execute(s -> query.get());
    }

    private List<String> tokens(String where, Object... args) {
        return tx.execute(s -> jdbc.queryForList("select access_token from social_account_tokens " + where, String.class, args));
    }

    private List<UUID> accounts() {
        return tx.execute(s -> jdbc.queryForList("select id from social_accounts", UUID.class));
    }

    private Integer snapshots(UUID account) {
        return tx.execute(s -> jdbc.queryForObject("select count(*) from stats_snapshots where account_id = ?", Integer.class, account));
    }

    private Integer update(String sql, Object... args) {
        return tx.execute(s -> sql.startsWith("select") ? jdbc.queryForList(sql, args).size() : jdbc.update(sql, args));
    }

    private void setAccount(User user, String review, String status) {
        RlsContext.asSystem(tx, () -> jdbc.update("update users set review_status = ?, status = ? where id = ?",
                review, status, user.getId()));
    }

    private UUID newBareAccount(UUID profile, String platform) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(INSERT_ACCOUNT + " returning id", UUID.class,
                profile, platform, "rls-" + UUID.randomUUID()));
    }

    private UUID newAccount(UUID profile, String platform) {
        UUID id = newBareAccount(profile, platform);
        RlsContext.asSystem(tx, () -> {
            jdbc.update(INSERT_TOKENS, id);
            jdbc.update(INSERT_SNAPSHOT, id, "2027-01-01");
        });
        return id;
    }

    private UUID newProfile(User user) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject("""
                insert into creator_profiles (user_id, display_name, public_handle)
                values (?, 'Stats', app.new_creator_handle('Stats')) returning id
                """, UUID.class, user.getId()));
    }

    private User newUser(UserRole role) {
        return RlsContext.asSystem(tx, () -> users.save(
                new User("stats-" + UUID.randomUUID() + "@example.com", "{noop}x", role, "Stats " + role, UiLocale.en)));
    }

    private static void signInAs(User user) {
        Jwt jwt = Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject(user.getId().toString())
                .claim("role", user.getRole().name())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }
}
