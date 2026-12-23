package iq.wasla.files;

import java.util.Set;

/** Must match the check constraint on files.purpose. */
public enum FilePurpose {
    ACCOUNT_DOCUMENT,
    AVATAR,
    LOGO,
    DELIVERABLE_SCREENSHOT,
    PAYMENT_RECEIPT,
    MESSAGE_ATTACHMENT;

    /** Logos and profile photos are served to anyone; every other purpose to its owner and admins. */
    public static final Set<FilePurpose> PUBLIC = Set.of(LOGO, AVATAR);

    public boolean isPublic() {
        return PUBLIC.contains(this);
    }

    /** A screenshot is a picture: no PDF. */
    public boolean imagesOnly() {
        return this == DELIVERABLE_SCREENSHOT;
    }
}
