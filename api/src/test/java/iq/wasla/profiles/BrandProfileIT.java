package iq.wasla.profiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jayway.jsonpath.JsonPath;

import iq.wasla.IntegrationTest;
import iq.wasla.Signups;
import iq.wasla.accounts.AccountMailer;
import iq.wasla.common.rls.RlsContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

/** PRD A3, A4, FR-03, NFR-03: the brand profile from sign-up to edit, end to end. */
@AutoConfigureMockMvc
class BrandProfileIT extends IntegrationTest {

    private static final String ME = "/api/v1/me/brand-profile";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'};
    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AccountMailer mailer;

    @Autowired
    JwtEncoder jwtEncoder;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    record Account(String id, String auth) {
    }

    @Test
    @DisplayName("PRD A3, A4: sign-up as a brand creates the profile, named after the account")
    void signUpCreatesTheProfile() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.userId").value(brand.id()))
                .andExpect(jsonPath("$.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.contactName").value(""))
                .andExpect(jsonPath("$.logo").value(nullValue()))
                .andExpect(jsonPath("$.website").value(""))
                .andExpect(jsonPath("$.industryId").value(""))
                .andExpect(jsonPath("$.country").value("IQ"))
                .andExpect(jsonPath("$.cityId").value(""))
                .andExpect(jsonPath("$.description").value(""))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    @DisplayName("PRD A4: a brand saves every field with a logo and reads them back; the account name follows")
    void brandUpdatesItsProfile() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        String logoId = upload(brand, "LOGO");

        save(brand, """
                {"name":"  Zain Coffee ","logoFileId":"%s","website":"https://zain.example/menu","industryId":"food_drink",
                 "country":"IQ","cityId":"erbil","description":"Coffee in Erbil."}
                """.formatted(logoId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Zain Coffee"))
                .andExpect(jsonPath("$.logo.id").value(logoId))
                .andExpect(jsonPath("$.logo.url").value("/api/v1/public/files/" + logoId));

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.name").value("Zain Coffee"))
                .andExpect(jsonPath("$.logo.contentType").value("image/png"))
                .andExpect(jsonPath("$.website").value("https://zain.example/menu"))
                .andExpect(jsonPath("$.industryId").value("food_drink"))
                .andExpect(jsonPath("$.country").value("IQ"))
                .andExpect(jsonPath("$.cityId").value("erbil"))
                .andExpect(jsonPath("$.description").value("Coffee in Erbil."));
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.displayName").value("Zain Coffee"));
        mvc.perform(get("/api/v1/public/files/" + logoId))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PNG));

        save(brand, """
                {"name":"Zain Coffee","logoFileId":null,"website":"","industryId":"","country":"","cityId":"","description":""}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logo").value(nullValue()))
                .andExpect(jsonPath("$.website").value(""))
                .andExpect(jsonPath("$.industryId").value(""))
                .andExpect(jsonPath("$.country").value("IQ"))
                .andExpect(jsonPath("$.cityId").value(""))
                .andExpect(jsonPath("$.description").value(""));
    }

    @Test
    @DisplayName("PRD A4: a missing or long name, a long description, an unknown industry, city or country and a bad URL are refused by field")
    void validationNamesTheField() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");

        refused(brand, "{\"name\":\" \"}", "name");
        refused(brand, "{\"name\":\"%s\"}".formatted("n".repeat(121)), "name");
        refused(brand, "{\"name\":\"Zain\",\"description\":\"%s\"}".formatted("d".repeat(601)), "description");
        refused(brand, "{\"name\":\"Zain\",\"industryId\":\"mining\"}", "industryId");
        refused(brand, "{\"name\":\"Zain\",\"cityId\":\"paris\"}", "cityId");
        refused(brand, "{\"name\":\"Zain\",\"country\":\"FR\"}", "country");
        for (String url : new String[] {"zain.example", "ftp://zain.example", "javascript:alert(1)", "https://", "http://bad host"}) {
            refused(brand, "{\"name\":\"Zain\",\"website\":\"%s\"}".formatted(url), "website");
        }

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.name").value("Zain Cafe"))
                .andExpect(jsonPath("$.website").value(""));
    }

    @Test
    @DisplayName("FR-03: someone else's file, a file with another purpose and an unknown file cannot become the logo")
    void logoMustBeTheCallersOwnLogoFile() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        Account other = signUp("BRAND", "Other Brand");

        for (String fileId : new String[] {upload(other, "LOGO"), upload(brand, "AVATAR"), UUID.randomUUID().toString()}) {
            save(brand, "{\"name\":\"Zain Cafe\",\"logoFileId\":\"%s\"}".formatted(fileId))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("file_not_allowed"));
        }

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.logo").value(nullValue()));
    }

    @Test
    @DisplayName("FR-03: a creator and an admin have no brand profile of their own; an anonymous request gets 401")
    void onlyABrandHasOne() throws Exception {
        Account creator = signUp("CREATOR", "Sara");
        String admin = bearer(UUID.randomUUID(), "ADMIN");

        for (String auth : new String[] {creator.auth(), admin}) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, auth))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("profile_not_found"));
            mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, auth)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Mine\"}"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("profile_not_found"));
        }
        mvc.perform(get(ME)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/brands/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("FR-03: a creator and another brand read a brand's profile by id; saving changes only the caller's own")
    void othersReadButCannotChange() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        Account other = signUp("BRAND", "Other Brand");
        Account creator = signUp("CREATOR", "Sara");
        String logoId = upload(brand, "LOGO");
        save(brand, "{\"name\":\"Zain Cafe\",\"logoFileId\":\"%s\",\"cityId\":\"basra\"}".formatted(logoId))
                .andExpect(status().isOk());
        String profileId = profileId(brand);

        for (String auth : new String[] {creator.auth(), other.auth()}) {
            mvc.perform(get("/api/v1/brands/" + profileId).header(HttpHeaders.AUTHORIZATION, auth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.userId").value(brand.id()))
                    .andExpect(jsonPath("$.name").value("Zain Cafe"))
                    .andExpect(jsonPath("$.cityId").value("basra"))
                    .andExpect(jsonPath("$.logo.url").value("/api/v1/public/files/" + logoId));
        }

        save(other, "{\"name\":\"Taken over\"}").andExpect(status().isOk());

        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, brand.auth()))
                .andExpect(jsonPath("$.name").value("Zain Cafe"));
        mvc.perform(get("/api/v1/brands/" + profileId(other)).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(jsonPath("$.name").value("Taken over"));
    }

    @Test
    @DisplayName("FR-03: an unknown or malformed id answers 404; a suspended brand's profile is hidden from all but admins")
    void unknownAndSuspendedAreNotFound() throws Exception {
        Account brand = signUp("BRAND", "Zain Cafe");
        Account creator = signUp("CREATOR", "Sara");
        String path = "/api/v1/brands/" + profileId(brand);

        for (String id : new String[] {UUID.randomUUID().toString(), "not-an-id"}) {
            mvc.perform(get("/api/v1/brands/" + id).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("profile_not_found"));
        }

        RlsContext.asSystem(tx, () -> jdbc.update(
                "update users set status = 'SUSPENDED' where id = ?", UUID.fromString(brand.id())));

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, creator.auth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("profile_not_found"));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(UUID.randomUUID(), "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Zain Cafe"));
    }

    @Test
    @DisplayName("PRD A4: the V007 backfill gives a brand that signed up before profiles existed a profile named after it")
    void backfillCreatesProfilesForOlderBrands() {
        String marker = UUID.randomUUID().toString();
        UUID oldBrand = oldAccount("BRAND", "Old Brand " + marker);
        UUID oldCreator = oldAccount("CREATOR", "Old Creator " + marker);
        assertThat(profileNames(oldBrand)).isEmpty();

        String backfill = backfillStatement();
        RlsContext.asSystem(tx, () -> jdbc.update(backfill));
        RlsContext.asSystem(tx, () -> jdbc.update(backfill));

        assertThat(profileNames(oldBrand)).containsExactly("Old Brand " + marker);
        assertThat(profileNames(oldCreator)).isEmpty();
    }

    /** The insert-select at the end of the migration itself, so the test cannot drift from it. */
    private static String backfillStatement() {
        String sql;
        try {
            sql = new ClassPathResource("db/migration/V007__brand_profiles.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Matcher matcher = Pattern.compile("insert into brand_profiles[^;]+", Pattern.CASE_INSENSITIVE).matcher(sql);
        assertThat(matcher.find()).isTrue();
        return matcher.group();
    }

    private UUID oldAccount(String role, String name) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForObject(
                "insert into users (email, role, display_name) values (?, ?, ?) returning id", UUID.class,
                "old-" + UUID.randomUUID() + "@example.com", role, name));
    }

    private List<String> profileNames(UUID userId) {
        return RlsContext.asSystem(tx, () -> jdbc.queryForList(
                "select name from brand_profiles where user_id = ?", String.class, userId));
    }

    private void refused(Account account, String body, String field) throws Exception {
        save(account, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"))
                .andExpect(jsonPath("$.fields." + field).isNotEmpty());
    }

    private ResultActions save(Account account, String body) throws Exception {
        return mvc.perform(put(ME).header(HttpHeaders.AUTHORIZATION, account.auth())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String profileId(Account account) throws Exception {
        return JsonPath.read(mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, account.auth()))
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String upload(Account account, String purpose) throws Exception {
        MvcResult result = mvc.perform(multipart("/api/v1/files")
                        .file(new MockMultipartFile("file", "logo.png", "image/png", PNG))
                        .param("purpose", purpose)
                        .header(HttpHeaders.AUTHORIZATION, account.auth()))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private Account signUp(String role, String name) throws Exception {
        MvcResult result = mvc.perform(Signups.signup("""
                        {"email":"%s","password":"correct horse battery","role":"%s","displayName":"%s","locale":"en"}
                        """.formatted("brand-" + UUID.randomUUID() + "@example.com", role, name)).with(fromNewAddress()))
                .andExpect(status().isCreated()).andReturn();
        String body = result.getResponse().getContentAsString();
        return new Account(JsonPath.read(body, "$.user.id"), "Bearer " + JsonPath.read(body, "$.accessToken"));
    }

    private static RequestPostProcessor fromNewAddress() {
        int n = IP.getAndIncrement();
        return request -> {
            request.setRemoteAddr("10.78.%d.%d".formatted((n >> 8) & 255, n & 255));
            return request;
        };
    }

    private String bearer(UUID userId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(userId.toString())
                .claim("role", role)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .build();
        return "Bearer " + jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
