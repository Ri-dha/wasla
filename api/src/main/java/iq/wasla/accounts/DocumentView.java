package iq.wasla.accounts;

import java.time.Instant;
import java.util.UUID;

import iq.wasla.files.FileView;
import iq.wasla.files.StoredFile;

public record DocumentView(
        UUID id,
        UUID userId,
        DocumentKind kind,
        DocumentDecision decision,
        String note,
        Instant uploadedAt,
        Instant decidedAt,
        UUID decidedByUserId,
        FileView file) {

    public static DocumentView forAdmin(AccountDocument document, StoredFile file) {
        return of(document, file, document.getDecidedBy());
    }

    // The owner is not told which admin decided.
    static DocumentView forOwner(AccountDocument document, StoredFile file) {
        return of(document, file, null);
    }

    private static DocumentView of(AccountDocument document, StoredFile file, UUID decidedBy) {
        return new DocumentView(document.getId(), document.getUserId(), document.getKind(), document.getDecision(),
                document.getNote(), document.getCreatedAt(), document.getDecidedAt(), decidedBy, FileView.of(file));
    }
}
