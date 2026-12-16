package iq.wasla.files;

import java.text.Normalizer;
import java.util.regex.Pattern;

final class FileNames {

    private static final int MAX_BASE_LENGTH = 100;

    // Control and format characters (bidi overrides can disguise an extension) and path or quote characters.
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Cn}\"<>:|?*/\\\\]");
    private static final Pattern EXTENSION = Pattern.compile("\\.[A-Za-z0-9]{1,5}$");

    private FileNames() {
    }

    /** A display name safe for a header and a download: no path, and an extension that matches the real type. */
    static String sanitise(String original, FileType type) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = UNSAFE.matcher(Normalizer.normalize(name, Normalizer.Form.NFC)).replaceAll("");
        name = EXTENSION.matcher(name.strip()).replaceFirst("");
        name = name.replaceAll("\\s+", " ").replaceAll("^[. ]+|[. ]+$", "");
        if (name.codePointCount(0, name.length()) > MAX_BASE_LENGTH) {
            name = name.substring(0, name.offsetByCodePoints(0, MAX_BASE_LENGTH)).strip();
        }
        return (name.isEmpty() ? "file" : name) + "." + type.extension();
    }
}
