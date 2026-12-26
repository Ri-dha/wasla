package iq.wasla.common.mail;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Renders every transactional email from message keys, as plain text and as HTML, in one layout:
 * a greeting, a paragraph, one button that opens a link, the link again as text, and a footer.
 *
 * <p>A template named {@code x} is nothing but six messages in each {@code messages_*.properties}:
 * {@code email.x.subject}, {@code .greeting}, {@code .body}, {@code .action} (the button label),
 * {@code .link-hint} and {@code .footer}. Messages may use named placeholders such as
 * {@code {name}}, filled from the variables passed to {@link #render}; the variable {@code link}
 * is required and is the button's target. Adding an email therefore needs no new code here.
 *
 * <p>The optional variable {@code note} is not a placeholder: it is shown as a quoted block under
 * the paragraph, with its line breaks.
 *
 * <p>Variables are user input (a display name): they are HTML-escaped in the HTML version and
 * are substituted in one pass, so a value that itself looks like a placeholder is not expanded.
 */
@Component
public class EmailTemplates {

    /** The variable every template needs: where the button goes. */
    public static final String LINK = "link";

    /** Optional: someone's own words, shown as a quoted block under the body, in whatever direction they read. */
    public static final String NOTE = "note";

    private static final Set<String> RTL_LANGUAGES = Set.of("ar", "ckb");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_-]*)}");

    private final MessageSource messages;

    public EmailTemplates(MessageSource messages) {
        this.messages = messages;
    }

    /**
     * @param templateKey the part after {@code email.}, e.g. {@code verify} or {@code reset}
     * @param locale      the reader's language; {@code ar} and {@code ckb} render right-to-left
     * @param vars        values for the placeholders; must contain {@link #LINK}
     */
    public RenderedEmail render(String templateKey, Locale locale, Map<String, String> vars) {
        String prefix = "email." + templateKey + ".";
        return render(prefix, prefix + "greeting", prefix + "link-hint", prefix + "footer", locale, vars);
    }

    /**
     * A template that shares its greeting, link hint and footer with others: only
     * {@code email.<templateKey>.subject}, {@code .body} and {@code .action} are its own. The
     * greeting and link hint are {@code email.<sharedKey>.greeting} and {@code .link-hint}; the
     * footer is the message {@code email.<footerKey>}.
     */
    public RenderedEmail render(String templateKey, String sharedKey, String footerKey, Locale locale, Map<String, String> vars) {
        return render("email." + templateKey + ".", "email." + sharedKey + ".greeting", "email." + sharedKey + ".link-hint",
                "email." + footerKey, locale, vars);
    }

    private RenderedEmail render(String prefix, String greetingKey, String linkHintKey, String footerKey, Locale locale,
            Map<String, String> vars) {
        String link = vars.get(LINK);
        if (link == null || link.isBlank()) {
            throw new IllegalArgumentException("Email template '" + prefix + "' needs the variable 'link'");
        }
        String brand = message("email.brand", locale, vars);
        String subject = message(prefix + "subject", locale, vars).replaceAll("\\p{Cntrl}+", " ").strip();
        String greeting = message(greetingKey, locale, vars);
        String body = message(prefix + "body", locale, vars);
        String action = message(prefix + "action", locale, vars);
        String linkHint = message(linkHintKey, locale, vars);
        String footer = message(footerKey, locale, vars);

        String note = vars.getOrDefault(NOTE, "").strip().replaceAll("\\R", "\n");

        String bodyAndNote = note.isEmpty() ? body : body + "\n\n" + note;
        String text = String.join("\n\n", greeting, bodyAndNote, action + ":\n" + link, footer) + "\n";
        String html = html(locale, brand, subject, greeting, body, action, linkHint, footer, link, note);
        return new RenderedEmail(subject, text, html);
    }

    /** The message with its named placeholders filled in; not escaped. */
    private String message(String key, Locale locale, Map<String, String> vars) {
        // No arguments, so the message source returns the text as written (no MessageFormat
        // parsing): braces and apostrophes in a translation mean themselves.
        String raw = messages.getMessage(key, null, locale);
        Matcher matcher = PLACEHOLDER.matcher(raw);
        StringBuilder filled = new StringBuilder();
        while (matcher.find()) {
            String value = vars.get(matcher.group(1));
            if (value == null) {
                throw new IllegalArgumentException("Message '" + key + "' needs the variable '" + matcher.group(1) + "'");
            }
            matcher.appendReplacement(filled, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(filled);
        return filled.toString();
    }

    private static boolean isRightToLeft(Locale locale) {
        return RTL_LANGUAGES.contains(locale.getLanguage());
    }

    /**
     * Table layout with inline styles only, which is what email clients render reliably. The
     * direction is set on every block, because some clients drop the attribute from html/body.
     */
    private static String html(Locale locale, String brand, String subject, String greeting, String body,
            String action, String linkHint, String footer, String link, String note) {
        boolean rtl = isRightToLeft(locale);
        String dir = rtl ? "rtl" : "ltr";
        String align = rtl ? "right" : "left";
        String font = "font-family:-apple-system,'Segoe UI',Tahoma,Arial,sans-serif;";
        String href = HtmlUtils.htmlEscape(link);
        return """
                <!DOCTYPE html>
                <html lang="%1$s" dir="%2$s">
                <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%4$s</title>
                </head>
                <body dir="%2$s" style="margin:0;padding:0;background-color:#f5f5f4;">
                <table role="presentation" dir="%2$s" width="100%%" cellpadding="0" cellspacing="0" border="0" style="background-color:#f5f5f4;">
                <tr>
                <td align="center" style="padding:24px 12px;">
                <table role="presentation" dir="%2$s" width="100%%" cellpadding="0" cellspacing="0" border="0" style="max-width:560px;background-color:#ffffff;border:1px solid #e7e5e4;border-radius:12px;">
                <tr>
                <td dir="%2$s" style="padding:28px 32px 0 32px;text-align:%3$s;%5$sfont-size:22px;font-weight:700;color:#0f766e;">%6$s</td>
                </tr>
                <tr>
                <td dir="%2$s" style="padding:20px 32px 0 32px;text-align:%3$s;%5$sfont-size:16px;line-height:1.6;color:#1c1917;">
                <p style="margin:0 0 12px 0;">%7$s</p>
                <p style="margin:0;">%8$s</p>%13$s
                </td>
                </tr>
                <tr>
                <td dir="%2$s" style="padding:24px 32px 0 32px;text-align:%3$s;">
                <a href="%11$s" target="_blank" style="display:inline-block;padding:12px 24px;background-color:#0f766e;border-radius:8px;%5$sfont-size:16px;font-weight:600;color:#ffffff;text-decoration:none;">%9$s</a>
                </td>
                </tr>
                <tr>
                <td dir="%2$s" style="padding:24px 32px 0 32px;text-align:%3$s;%5$sfont-size:13px;line-height:1.6;color:#57534e;">
                <p style="margin:0 0 4px 0;">%10$s</p>
                <p dir="ltr" style="margin:0;text-align:%3$s;word-break:break-all;"><a href="%11$s" target="_blank" style="color:#0f766e;">%11$s</a></p>
                </td>
                </tr>
                <tr>
                <td dir="%2$s" style="padding:24px 32px 28px 32px;text-align:%3$s;%5$sfont-size:13px;line-height:1.6;color:#57534e;">
                <p style="margin:0;padding-top:16px;border-top:1px solid #e7e5e4;">%12$s</p>
                </td>
                </tr>
                </table>
                </td>
                </tr>
                </table>
                </body>
                </html>
                """.formatted(
                HtmlUtils.htmlEscape(locale.toLanguageTag()), dir, align,
                HtmlUtils.htmlEscape(subject), font, HtmlUtils.htmlEscape(brand),
                HtmlUtils.htmlEscape(greeting), HtmlUtils.htmlEscape(body), HtmlUtils.htmlEscape(action),
                HtmlUtils.htmlEscape(linkHint), href, HtmlUtils.htmlEscape(footer), noteBlock(note));
    }

    /** dir="auto" and the isolate keep a note in another language or direction from reordering the text around it. */
    private static String noteBlock(String note) {
        if (note.isEmpty()) {
            return "";
        }
        return """

                <blockquote dir="auto" style="margin:16px 0 0 0;padding:12px 16px;background-color:#f5f5f4;border:1px solid #e7e5e4;border-radius:8px;unicode-bidi:isolate;text-align:start;overflow-wrap:anywhere;word-break:break-word;">%s</blockquote>"""
                .formatted(HtmlUtils.htmlEscape(note).replace("\n", "<br>\n"));
    }
}
