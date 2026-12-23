package iq.wasla.files;

import java.util.UUID;

/**
 * Opens a private file to someone who is not its owner. The module the file is attached in
 * implements it, so files need not know about that module; row-level security holds the same rule.
 */
public interface FileReadRule {

    boolean mayRead(StoredFile file, UUID userId);
}
