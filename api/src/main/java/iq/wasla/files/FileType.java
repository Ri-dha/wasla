package iq.wasla.files;

import java.util.Arrays;
import java.util.Optional;

/** The upload types we accept, recognised by their first bytes and never by name or client header. */
enum FileType {
    PDF("application/pdf", "pdf", new byte[] {'%', 'P', 'D', 'F', '-'}),
    JPEG("image/jpeg", "jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("image/png", "png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

    static final int HEAD_LENGTH = 8;

    private final String contentType;
    private final String extension;
    private final byte[] magic;

    FileType(String contentType, String extension, byte[] magic) {
        this.contentType = contentType;
        this.extension = extension;
        this.magic = magic;
    }

    String contentType() {
        return contentType;
    }

    String extension() {
        return extension;
    }

    boolean isImage() {
        return this != PDF;
    }

    static Optional<FileType> sniff(byte[] head) {
        return Arrays.stream(values())
                .filter(type -> head.length >= type.magic.length
                        && Arrays.equals(head, 0, type.magic.length, type.magic, 0, type.magic.length))
                .findFirst();
    }
}
