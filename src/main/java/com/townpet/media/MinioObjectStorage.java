package com.townpet.media;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PostPolicy;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("production")
@Primary
final class MinioObjectStorage implements ObjectStoragePort, HealthIndicator {
  private final MinioClient client;
  /**
   * MinIO's default. Without it the client asks the server first, and the public address answers
   * only for files.
   */
  private static final String REGION = "us-east-1";

  private final MinioClient presignClient;
  private final String publicEndpoint;
  private final String bucket;
  private final int expirySeconds;
  private final Clock clock;
  private final MeterRegistry metrics;

  MinioObjectStorage(MinioStorageProperties properties, MeterRegistry metrics,
      Clock clock) {
    client =
        MinioClient.builder()
            .endpoint(properties.endpoint())
            .credentials(properties.accessKey(), properties.secretKey())
            .region(REGION)
            .build();
    presignClient =
        MinioClient.builder()
            .endpoint(properties.publicEndpoint())
            .credentials(properties.accessKey(), properties.secretKey())
            .region(REGION)
            .build();
    publicEndpoint = properties.publicEndpoint().replaceAll("/$", "");
    bucket = properties.bucket();
    expirySeconds = properties.presignExpirySeconds();
    this.metrics = metrics;
    try {
      if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
        client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
      }
    } catch (Exception exception) {
      throw new IllegalStateException("Could not initialize MinIO bucket", exception);
    }
    this.clock = clock;
  }

  @Override
  public String createUploadUrl(
      String objectKey, String contentType, long byteSize, Instant expiresAt) {
    return propertiesEndpoint() + "/" + bucket;
  }

  private String propertiesEndpoint() {
    return publicEndpoint;
  }

  @Override
  public Map<String, String> createUploadFields(
      String objectKey, String contentType, long byteSize, Instant expiresAt) {
    Timer.Sample sample = Timer.start(metrics);
    try {
      PostPolicy policy =
          new PostPolicy(
              bucket,
              ZonedDateTime.ofInstant(
                  expiresAt.isBefore(Instant.now(clock).plusSeconds(expirySeconds))
                      ? expiresAt
                      : Instant.now(clock).plusSeconds(expirySeconds),
                  ZoneOffset.UTC));
      policy.addEqualsCondition("key", objectKey);
      policy.addEqualsCondition("Content-Type", contentType);
      policy.addContentLengthRangeCondition(byteSize, byteSize);
      Map<String, String> fields = client.getPresignedPostFormData(policy);
      sample.stop(operationTimer("create_upload_fields", "success"));
      return fields;
    } catch (Exception exception) {
      sample.stop(operationTimer("create_upload_fields", "failure"));
      throw new IllegalStateException("Could not create MinIO upload form", exception);
    }
  }

  @Override
  public String createReadUrl(String objectKey, Instant expiresAt) {
    Timer.Sample sample = Timer.start(metrics);
    try {
      String url = presignClient.getPresignedObjectUrl(
          GetPresignedObjectUrlArgs.builder()
              .method(Method.GET)
              .bucket(bucket)
              .object(objectKey)
              .expiry(
                  Math.min(
                      expirySeconds,
                      Math.max(
                          1, (int) (expiresAt.getEpochSecond() - Instant.now(clock).getEpochSecond()))),
                  TimeUnit.SECONDS)
              .build());
      sample.stop(operationTimer("create_read_url", "success"));
      return url;
    } catch (Exception exception) {
      sample.stop(operationTimer("create_read_url", "failure"));
      throw new IllegalStateException("Could not create MinIO read URL", exception);
    }
  }

  @Override
  public Optional<StoredObject> inspect(String objectKey) {
    Timer.Sample sample = Timer.start(metrics);
    try {
      byte[] content;
      String contentType;
      try (GetObjectResponse input =
          client.getObject(GetObjectArgs.builder().bucket(bucket).object(objectKey).build())) {
        content = input.readAllBytes();
        contentType = Objects.requireNonNullElse(input.headers().get("Content-Type"), "");
      }
      Optional<StoredObject> result = Optional.of(
          new StoredObject(
              content,
              contentType,
              content.length,
              sha256(content),
              MediaContentSniffer.detect(content),
              MediaImageDimensions.inspect(contentType, content).orElse(null),
              contentType.startsWith("image/") && PhotoLocation.isIn(content)));
      sample.stop(operationTimer("inspect", "success"));
      return result;
    } catch (io.minio.errors.ErrorResponseException exception) {
      if ("NoSuchKey".equals(exception.errorResponse().code())) {
        sample.stop(operationTimer("inspect", "not_found"));
        return Optional.empty();
      }
      sample.stop(operationTimer("inspect", "failure"));
      throw new IllegalStateException("Could not inspect MinIO object", exception);
    } catch (Exception exception) {
      sample.stop(operationTimer("inspect", "failure"));
      throw new IllegalStateException("Could not inspect MinIO object", exception);
    }
  }

  @Override
  public void store(String objectKey, String contentType, byte[] content) {
    Timer.Sample sample = Timer.start(metrics);
    try {
      client.putObject(
          PutObjectArgs.builder().bucket(bucket).object(objectKey).contentType(contentType).stream(
                  new java.io.ByteArrayInputStream(content), content.length, -1)
              .build());
      sample.stop(operationTimer("store", "success"));
    } catch (Exception exception) {
      sample.stop(operationTimer("store", "failure"));
      throw new IllegalStateException("Could not store MinIO object", exception);
    }
  }

  @Override
  public void delete(String objectKey) {
    Timer.Sample sample = Timer.start(metrics);
    try {
      client.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
      sample.stop(operationTimer("delete", "success"));
    } catch (Exception exception) {
      sample.stop(operationTimer("delete", "failure"));
      throw new IllegalStateException("Could not delete MinIO object", exception);
    }
  }

  @Override
  public List<String> keys(String prefix) {
    Timer.Sample sample = Timer.start(metrics);
    try {
      List<String> keys = new ArrayList<>();
      for (var item :
          client.listObjects(
              ListObjectsArgs.builder().bucket(bucket).prefix(prefix).recursive(true).build())) {
        keys.add(item.get().objectName());
      }
      sample.stop(operationTimer("list", "success"));
      return keys;
    } catch (Exception exception) {
      sample.stop(operationTimer("list", "failure"));
      throw new IllegalStateException("Could not list MinIO objects", exception);
    }
  }

  @Override
  public Health health() {
    try {
      client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
      return Health.up().withDetail("dependency", "minio").build();
    } catch (Exception exception) {
      return Health.down(exception).withDetail("dependency", "minio").build();
    }
  }

  private Timer operationTimer(String operation, String outcome) {
    return metrics.timer(
        "townpet.minio.operation.duration", "operation", operation, "outcome", outcome);
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is required", exception);
    }
  }
}

@org.springframework.boot.context.properties.ConfigurationProperties(prefix = "townpet.media.minio")
record MinioStorageProperties(
    String endpoint,
    String publicEndpoint,
    String accessKey,
    String secretKey,
    String bucket,
    int presignExpirySeconds) {}
