package com.townpet.media;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.lang.Nullable;

interface ObjectStoragePort {
  String createUploadUrl(String objectKey, String contentType, long byteSize, Instant expiresAt);

  default Map<String, String> createUploadFields(
      String objectKey, String contentType, long byteSize, Instant expiresAt) {
    return Map.of();
  }

  default String createReadUrl(String objectKey, Instant expiresAt) {
    return createUploadUrl(objectKey, "application/octet-stream", 0, expiresAt);
  }

  Optional<StoredObject> inspect(String objectKey);

  void store(String objectKey, String contentType, byte[] content);

  void delete(String objectKey);

  /** The keys of all files that start with this. */
  List<String> keys(String prefix);
}

/** What one reading of a file gave; the content is the very one that the rest describes. */
record StoredObject(
    byte[] content,
    String contentType,
    long byteSize,
    String checksumSha256,
    String detectedContentType,
    @Nullable MediaImageDimensions.ImageDimensions imageDimensions,
    boolean showsLocation) {}
