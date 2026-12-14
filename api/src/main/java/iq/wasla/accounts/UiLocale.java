package iq.wasla.accounts;

/** Supported UI and email languages. Arabic and Kurdish (Sorani, ckb) are right-to-left. */
public enum UiLocale {
    ar,
    en,
    ckb;

    public java.util.Locale toJavaLocale() {
        return java.util.Locale.forLanguageTag(name());
    }
}
