package iq.wasla.common.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/** FR-02 and the i18n convention: the verification email exists in en, ar and ckb, RTL where needed. */
class EmailTemplatesTest {

    private static final String LINK = "http://localhost:3000/ar/verify-email?token=abc123&x=1";

    private final EmailTemplates templates = new EmailTemplates(messages());

    /** The real messages*.properties, read the way Spring Boot configures them (UTF-8, no system-locale fallback). */
    static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private RenderedEmail verify(String language, String name) {
        return templates.render("verify", Locale.forLanguageTag(language),
                Map.of("name", name, "link", LINK, "hours", "48"));
    }

    @Test
    void rendersEnglishLeftToRight() {
        RenderedEmail email = verify("en", "Sara");

        assertThat(email.subject()).isEqualTo("Confirm your email for Wasla");
        assertThat(email.textBody()).contains("Hi Sara,").contains("48 hours").contains(LINK)
                .doesNotContain("<").doesNotContain("{");
        assertThat(email.htmlBody()).contains("<html lang=\"en\" dir=\"ltr\">").contains("Hi Sara,")
                .contains("Confirm my email").contains("text-align:left")
                .doesNotContain("dir=\"rtl\"").doesNotContain("{");
    }

    @Test
    void rendersArabicRightToLeft() {
        RenderedEmail email = verify("ar", "سارة");

        assertThat(email.subject()).isEqualTo("أكّد بريدك الإلكتروني في وصلة");
        assertThat(email.textBody()).contains("مرحباً سارة،").contains(LINK).doesNotContain("{");
        assertThat(email.htmlBody()).contains("<html lang=\"ar\" dir=\"rtl\">").contains("<body dir=\"rtl\"")
                .contains("مرحباً سارة،").contains("تأكيد بريدي الإلكتروني").contains("text-align:right");
    }

    @Test
    void rendersKurdishSoraniRightToLeft() {
        RenderedEmail email = verify("ckb", "سارا");

        assertThat(email.subject()).isEqualTo("ئیمەیڵەکەت لە وەسڵە پشتڕاست بکەرەوە");
        assertThat(email.textBody()).contains("سڵاو سارا،").contains(LINK).doesNotContain("{");
        assertThat(email.htmlBody()).contains("<html lang=\"ckb\" dir=\"rtl\">").contains("<body dir=\"rtl\"")
                .contains("سڵاو سارا،").contains("پشتڕاستکردنەوەی ئیمەیڵەکەم").contains("text-align:right");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ar", "ckb"})
    void theLinkIsTheButtonTargetAndIsAlsoShownAsText(String language) {
        RenderedEmail email = verify(language, "Sara");

        String escapedLink = LINK.replace("&", "&amp;");
        assertThat(email.htmlBody()).contains("<a href=\"" + escapedLink + "\"").contains(">" + escapedLink + "</a>");
        // The raw ampersand would be invalid HTML.
        assertThat(email.htmlBody()).doesNotContain("abc123&x=1");
        assertThat(email.textBody()).contains(LINK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ar", "ckb"})
    void everyLanguageHasItsOwnTranslation(String language) {
        RenderedEmail english = verify("en", "Sara");
        RenderedEmail email = verify(language, "Sara");

        assertThat(email.subject()).isNotBlank();
        if (!language.equals("en")) {
            assertThat(email.subject()).isNotEqualTo(english.subject());
            assertThat(email.textBody()).doesNotContain("Confirm").doesNotContain("Thanks");
        }
    }

    @Test
    void escapesTheDisplayNameInHtmlButNotInText() {
        String name = "<script>alert(\"x\")</script> & Co";

        RenderedEmail email = verify("en", name);

        assertThat(email.htmlBody()).doesNotContain("<script>")
                .contains("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp; Co");
        assertThat(email.textBody()).contains("Hi " + name + ",");
    }

    @Test
    void aNameThatLooksLikeAPlaceholderIsNotExpanded() {
        RenderedEmail email = verify("en", "{link}");

        assertThat(email.textBody()).contains("Hi {link},");
    }

    @Test
    void anUnknownLanguageFallsBackToEnglish() {
        RenderedEmail email = verify("fr", "Sara");

        assertThat(email.subject()).isEqualTo("Confirm your email for Wasla");
        assertThat(email.htmlBody()).contains("dir=\"ltr\"");
    }

    @Test
    void theLinkIsRequired() {
        assertThatThrownBy(() -> templates.render("verify", Locale.ENGLISH, Map.of("name", "Sara", "hours", "48")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("link");
    }

    @Test
    void aMissingVariableIsAnErrorNotABrokenEmail() {
        assertThatThrownBy(() -> templates.render("verify", Locale.ENGLISH, Map.of("link", LINK, "hours", "48")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name");
    }

    private static final String RESET_LINK = "http://localhost:3000/en/reset-password?token=reset456";

    private RenderedEmail reset(String language, String name) {
        return templates.render("reset", Locale.forLanguageTag(language), Map.of("name", name, "link", RESET_LINK));
    }

    @Test
    void rendersThePasswordResetInEnglish() {
        RenderedEmail email = reset("en", "Sara");

        assertThat(email.subject()).isEqualTo("Reset your Wasla password");
        assertThat(email.textBody()).contains("Hi Sara,").contains("1 hour").contains(RESET_LINK)
                .contains("Your password has not been changed").doesNotContain("{");
        assertThat(email.htmlBody()).contains("<html lang=\"en\" dir=\"ltr\">").contains("Choose a new password")
                .contains("<a href=\"" + RESET_LINK + "\"").doesNotContain("dir=\"rtl\"").doesNotContain("{");
    }

    @Test
    void rendersThePasswordResetInArabicRightToLeft() {
        RenderedEmail email = reset("ar", "سارة");

        assertThat(email.subject()).isEqualTo("إعادة تعيين كلمة المرور في وصلة");
        assertThat(email.textBody()).contains("مرحباً سارة،").contains("ساعة واحدة").contains(RESET_LINK)
                .contains("لم يتم تغيير كلمة المرور").doesNotContain("{");
        assertThat(email.htmlBody()).contains("<html lang=\"ar\" dir=\"rtl\">").contains("<body dir=\"rtl\"")
                .contains("اختيار كلمة مرور جديدة").contains("<a href=\"" + RESET_LINK + "\"");
    }

    @Test
    void rendersThePasswordResetInKurdishSoraniRightToLeft() {
        RenderedEmail email = reset("ckb", "سارا");

        assertThat(email.subject()).isEqualTo("وشەی نهێنیی وەسڵە نوێ بکەرەوە");
        assertThat(email.textBody()).contains("سڵاو سارا،").contains("یەک کاتژمێر").contains(RESET_LINK)
                .contains("وشەی نهێنییەکەت نەگۆڕدراوە").doesNotContain("{");
        assertThat(email.htmlBody()).contains("<html lang=\"ckb\" dir=\"rtl\">").contains("<body dir=\"rtl\"")
                .contains("هەڵبژاردنی وشەی نهێنیی نوێ").contains("<a href=\"" + RESET_LINK + "\"");
    }

    @Test
    void thePasswordResetEscapesTheDisplayName() {
        assertThat(reset("ar", "<b>x</b>").htmlBody()).doesNotContain("<b>x</b>").contains("&lt;b&gt;x&lt;/b&gt;");
    }
}
