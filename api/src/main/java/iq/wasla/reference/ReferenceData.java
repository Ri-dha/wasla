package iq.wasla.reference;

import java.util.List;

import iq.wasla.common.web.ApiException;
import iq.wasla.reference.ReferenceView.ReferenceItem;
import iq.wasla.reference.ReferenceView.ReferenceLabel;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** The active reference lists (P-01). Rows change only through migrations, so they are read once. */
@Service
public class ReferenceData {

    private static final List<ReferenceItem> COUNTRIES =
            List.of(new ReferenceItem("IQ", new ReferenceLabel("Iraq", "العراق", "عێراق")));

    private final JdbcTemplate jdbc;
    private volatile ReferenceView lists;

    ReferenceData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ReferenceView lists() {
        ReferenceView loaded = lists;
        if (loaded == null) {
            loaded = new ReferenceView(load("niches"), load("industries"), load("cities"), load("languages"),
                    COUNTRIES);
            lists = loaded;
        }
        return loaded;
    }

    public String requireNiche(String id) {
        return require(lists().niches(), id, "nicheIds");
    }

    public String requireIndustry(String id) {
        return require(lists().industries(), id, "industryId");
    }

    public String requireCity(String id) {
        return require(lists().cities(), id, "cityId");
    }

    public String requireLanguage(String id) {
        return require(lists().languages(), id, "languageIds");
    }

    public String requireCountry(String id) {
        return require(lists().countries(), id, "country");
    }

    private static String require(List<ReferenceItem> items, String id, String field) {
        if (id == null || items.stream().noneMatch(item -> item.id().equals(id))) {
            throw ApiException.invalidField(field, "Choose a value from the list");
        }
        return id;
    }

    private List<ReferenceItem> load(String table) {
        return jdbc.query("select id, label_en, label_ar, label_ckb from " + table
                + " where active order by sort_order, id",
                (rs, row) -> new ReferenceItem(rs.getString("id"), new ReferenceLabel(rs.getString("label_en"),
                        rs.getString("label_ar"), rs.getString("label_ckb"))));
    }
}
