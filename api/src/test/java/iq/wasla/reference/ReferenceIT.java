package iq.wasla.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import iq.wasla.IntegrationTest;
import iq.wasla.common.rls.RlsContext;
import iq.wasla.common.web.ApiException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/** THE-13 P-01 (FR-05, NFR-03): the reference lists, their public endpoint and their row-level security. */
@AutoConfigureMockMvc
class ReferenceIT extends IntegrationTest {

    private static final String[] TABLES = {"niches", "industries", "cities", "languages"};

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    ReferenceData reference;

    @Test
    @DisplayName("FR-05: a request that is not signed in gets every list with labels in three languages")
    void anonymousReadsAllListsInThreeLanguages() throws Exception {
        mvc.perform(get("/api/v1/reference"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "max-age=3600, public"))
                .andExpect(jsonPath("$.niches.length()").value(18))
                .andExpect(jsonPath("$.niches[0].id").value("food"))
                .andExpect(jsonPath("$.niches[0].label.en").value("Food"))
                .andExpect(jsonPath("$.niches[0].label.ar").value("الطعام"))
                .andExpect(jsonPath("$.niches[0].label.ckb").value("خواردن"))
                .andExpect(jsonPath("$.niches[17].id").value("music"))
                .andExpect(jsonPath("$.industries.length()").value(8))
                .andExpect(jsonPath("$.industries[0].id").value("beauty_skincare"))
                .andExpect(jsonPath("$.cities.length()").value(9))
                .andExpect(jsonPath("$.cities[2].id").value("erbil"))
                .andExpect(jsonPath("$.cities[2].label.ckb").value("هەولێر"))
                .andExpect(jsonPath("$.languages[*].id").value(org.hamcrest.Matchers.contains("ar", "ckb", "en")))
                .andExpect(jsonPath("$.countries.length()").value(1))
                .andExpect(jsonPath("$.countries[0].id").value("IQ"))
                .andExpect(jsonPath("$.countries[0].label.ar").value("العراق"));
    }

    @Test
    @DisplayName("NFR-03: every reference table has row-level security and is readable without a user")
    void tablesAreReadableByAnyone() {
        for (String table : TABLES) {
            Boolean rls = jdbc.queryForObject("select relrowsecurity from pg_class where relname = ?", Boolean.class,
                    table);
            assertThat(rls).as(table).isTrue();
            Integer rows = tx.execute(s -> jdbc.queryForObject("select count(*) from " + table, Integer.class));
            assertThat(rows).as(table).isPositive();
        }
    }

    @Test
    @DisplayName("NFR-03: the API role cannot insert, update or delete reference rows, even as system")
    void apiRoleCannotWrite() {
        for (String table : TABLES) {
            assertDenied("insert into " + table + " (id, label_en, label_ar, label_ckb, sort_order) "
                    + "values ('x', 'x', 'x', 'x', 999)");
            assertDenied("update " + table + " set label_en = 'x'");
            assertDenied("delete from " + table);
        }
    }

    @Test
    @DisplayName("FR-05: an id outside a list is refused as validation_failed naming the field")
    void unknownIdsAreRefused() {
        assertThat(reference.requireNiche("food")).isEqualTo("food");
        assertThat(reference.requireIndustry("retail")).isEqualTo("retail");
        assertThat(reference.requireCity("basra")).isEqualTo("basra");
        assertThat(reference.requireLanguage("ckb")).isEqualTo("ckb");
        assertThat(reference.requireCountry("IQ")).isEqualTo("IQ");

        assertRefused(() -> reference.requireNiche("knitting"), "nicheIds");
        assertRefused(() -> reference.requireIndustry("food"), "industryId");
        assertRefused(() -> reference.requireCity(null), "cityId");
        assertRefused(() -> reference.requireLanguage("fr"), "languageIds");
        assertRefused(() -> reference.requireCountry("JO"), "country");
    }

    private void assertDenied(String sql) {
        assertThatThrownBy(() -> RlsContext.asSystem(tx, () -> jdbc.update(sql)))
                .as(sql).rootCause().hasMessageContaining("permission denied");
    }

    private static void assertRefused(Runnable call, String field) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status().value()).isEqualTo(400);
            assertThat(e.code()).isEqualTo("validation_failed");
            assertThat(e.field()).isEqualTo(field);
        });
    }
}
