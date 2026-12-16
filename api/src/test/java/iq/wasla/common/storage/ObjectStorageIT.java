package iq.wasla.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Random;
import java.util.UUID;

import iq.wasla.IntegrationTest;
import iq.wasla.common.storage.ObjectStorage.StoredObject;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import software.amazon.awssdk.services.s3.S3Client;

/** NFR-04: objects live in a private SeaweedFS bucket reached with credentials from the environment. */
class ObjectStorageIT extends IntegrationTest {

    @Autowired
    ObjectStorage storage;

    @Autowired
    S3Client s3;

    @Autowired
    StorageProperties properties;

    @Test
    void putThenGetReturnsTheSameBytes() throws Exception {
        byte[] bytes = new byte[300_000];
        new Random(37).nextBytes(bytes);
        String key = "test/" + UUID.randomUUID();

        storage.put(key, "application/pdf", bytes.length, new ByteArrayInputStream(bytes));

        try (StoredObject object = storage.get(key).orElseThrow()) {
            assertThat(object.content().readAllBytes()).isEqualTo(bytes);
            assertThat(object.length()).isEqualTo(bytes.length);
            assertThat(object.contentType()).isEqualTo("application/pdf");
        }
    }

    @Test
    void deleteRemovesTheObject() {
        String key = "test/" + UUID.randomUUID();
        storage.put(key, "image/png", 3, new ByteArrayInputStream(new byte[] {1, 2, 3}));

        storage.delete(key);

        assertThat(storage.get(key)).isEmpty();
    }

    @Test
    void missingKeyIsEmptyAndDeletingItIsHarmless() {
        String key = "test/" + UUID.randomUUID();

        assertThat(storage.get(key)).isEmpty();
        assertThatCode(() -> storage.delete(key)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("NFR-04: the bucket is private, a request without credentials is refused")
    void anonymousReadIsRefused() throws Exception {
        String key = "test/" + UUID.randomUUID();
        storage.put(key, "image/png", 3, new ByteArrayInputStream(new byte[] {1, 2, 3}));

        HttpResponse<Void> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(storageEndpoint() + "/" + properties.bucket() + "/" + key)).build(),
                HttpResponse.BodyHandlers.discarding());

        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void bucketIsCreatedOnlyWhenAllowed() {
        S3ObjectStorage other = new S3ObjectStorage(s3, "missing-" + UUID.randomUUID());

        // As in the prod profile.
        assertThatThrownBy(() -> other.ensureBucket(false, Duration.ZERO))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("does not exist");

        other.ensureBucket(true, Duration.ZERO);
        assertThatCode(() -> other.ensureBucket(false, Duration.ZERO)).doesNotThrowAnyException();
    }
}
