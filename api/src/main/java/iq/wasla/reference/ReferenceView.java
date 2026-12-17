package iq.wasla.reference;

import java.util.List;

public record ReferenceView(List<ReferenceItem> niches, List<ReferenceItem> industries, List<ReferenceItem> cities,
        List<ReferenceItem> languages, List<ReferenceItem> countries) {

    public record ReferenceItem(String id, ReferenceLabel label) {
    }

    public record ReferenceLabel(String en, String ar, String ckb) {
    }
}
