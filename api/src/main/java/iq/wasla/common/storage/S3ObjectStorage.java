package iq.wasla.common.storage;

import java.io.InputStream;
import java.time.Duration;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

class S3ObjectStorage implements ObjectStorage {

    private static final Logger log = LoggerFactory.getLogger(S3ObjectStorage.class);

    private final S3Client s3;
    private final String bucket;

    S3ObjectStorage(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public void put(String key, String contentType, long length, InputStream content) {
        try {
            s3.putObject(b -> b.bucket(bucket).key(key).contentType(contentType).contentLength(length),
                    RequestBody.fromInputStream(content, length));
        } catch (SdkException e) {
            throw new StorageException("Could not store object " + key, e);
        }
    }

    @Override
    public Optional<StoredObject> get(String key) {
        try {
            ResponseInputStream<GetObjectResponse> in = s3.getObject(b -> b.bucket(bucket).key(key));
            GetObjectResponse response = in.response();
            return Optional.of(new StoredObject(in, response.contentLength(), response.contentType()));
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (SdkException e) {
            throw new StorageException("Could not read object " + key, e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3.deleteObject(b -> b.bucket(bucket).key(key));
        } catch (SdkException e) {
            throw new StorageException("Could not delete object " + key, e);
        }
    }

    /**
     * Fails start-up when the bucket is missing, unless {@code createIfMissing}. Waits up to
     * {@code patience} for the store to answer, since it may still be starting next to the API.
     */
    void ensureBucket(boolean createIfMissing, Duration patience) {
        long deadline = System.nanoTime() + patience.toNanos();
        while (true) {
            try {
                if (bucketExists()) {
                    return;
                }
                if (!createIfMissing) {
                    throw new IllegalStateException("Storage bucket '" + bucket + "' does not exist. Create it "
                            + "(private, no public read) before starting the API; it is created automatically "
                            + "only in the dev and test profiles. See WASLA_S3_BUCKET and WASLA_S3_ENDPOINT.");
                }
                createBucket();
                log.info("Created storage bucket '{}'", bucket);
                return;
            } catch (SdkException e) {
                boolean credentials = e instanceof S3Exception s3e && s3e.statusCode() < 500;
                if (credentials || System.nanoTime() >= deadline) {
                    throw new IllegalStateException("Cannot check storage bucket '" + bucket
                            + "': is the object store reachable at WASLA_S3_ENDPOINT, and are WASLA_S3_ACCESS_KEY "
                            + "and WASLA_S3_SECRET_KEY right?", e);
                }
                log.warn("Object store not ready yet ({}), trying again", e.getMessage());
                sleep(Duration.ofSeconds(2));
            }
        }
    }

    private boolean bucketExists() {
        try {
            s3.headBucket(b -> b.bucket(bucket));
            return true;
        } catch (NoSuchBucketException e) {
            return false;
        } catch (S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    private void createBucket() {
        try {
            s3.createBucket(b -> b.bucket(bucket));
        } catch (BucketAlreadyOwnedByYouException e) {
            // Another instance created it between the check and here.
        }
    }

    private static void sleep(Duration time) {
        try {
            Thread.sleep(time);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the object store", e);
        }
    }
}
