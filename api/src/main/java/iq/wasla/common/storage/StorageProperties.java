package iq.wasla.common.storage;

import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** S3 settings for SeaweedFS; the keys come from WASLA_S3_ACCESS_KEY and WASLA_S3_SECRET_KEY. */
@Validated
@ConfigurationProperties("wasla.storage")
public record StorageProperties(
        @NotBlank String endpoint,
        String region,
        @NotBlank String accessKey,
        @NotBlank String secretKey,
        @NotBlank String bucket,
        Boolean pathStyleAccess) {

    public StorageProperties {
        if (region == null || region.isBlank()) {
            region = "us-east-1";
        }
        if (bucket == null || bucket.isBlank()) {
            bucket = "wasla";
        }
        if (pathStyleAccess == null) {
            pathStyleAccess = true;
        }
    }

    @Override
    public String toString() {
        return "StorageProperties[endpoint=" + endpoint + ", region=" + region + ", bucket=" + bucket
                + ", pathStyleAccess=" + pathStyleAccess + "]";
    }
}
