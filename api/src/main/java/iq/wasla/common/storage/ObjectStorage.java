package iq.wasla.common.storage;

import java.io.InputStream;
import java.util.Optional;

/** The private object store. Objects are reached through the API only, never by a public URL. */
public interface ObjectStorage {

    void put(String key, String contentType, long length, InputStream content);

    /** Empty when there is no object under {@code key}. The caller closes the stream. */
    Optional<StoredObject> get(String key);

    /** Does nothing when the key does not exist. */
    void delete(String key);

    record StoredObject(InputStream content, long length, String contentType) implements AutoCloseable {

        @Override
        public void close() throws java.io.IOException {
            content.close();
        }
    }
}
