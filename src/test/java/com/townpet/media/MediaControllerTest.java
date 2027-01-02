package com.townpet.media;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.identity.MfaTestSupport;
import com.townpet.support.PostgresSpringTest;
import jakarta.servlet.http.Cookie;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@PostgresSpringTest
class MediaControllerTest {
  private static final byte[] JPEG_BYTES = jpeg(1, 1);
  private static final String CHECKSUM = checksum(JPEG_BYTES);

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired LocalObjectStorage storage;
  @Autowired MediaService media;
  @Autowired PlatformTransactionManager transactions;

  @BeforeEach
  void resetState() {
    jdbc.update("DELETE FROM security_rate_limit_window WHERE bucket = 'media-upload'");
    storage.keys("").forEach(storage::delete);
    jdbc.update("DELETE FROM upload_asset");
    jdbc.update("DELETE FROM publication");
  }

  @Test
  void aFileSentAfterTheCheckDoesNotReplaceTheCheckedOne() throws Exception {
    String assetId = createUpload(login("demo-member-1@townpet.local"));
    String sentTo = objectKey(assetId);
    storage.put(sentTo, "image/jpeg", JPEG_BYTES);
    media.finalizeUpload(
        UUID.fromString("00000000-0000-4000-8000-000000000201"),
        UUID.fromString(assetId),
        CHECKSUM);
    String shown = objectKey(assetId);
    org.assertj.core.api.Assertions.assertThat(storage.keys("")).containsExactly(shown);

    storage.put(sentTo, "image/jpeg", new byte[JPEG_BYTES.length]);

    org.assertj.core.api.Assertions.assertThat(shown).startsWith("uploads/").isNotEqualTo(sentTo);
    org.assertj.core.api.Assertions.assertThat(storage.inspect(shown).orElseThrow().content())
        .isEqualTo(JPEG_BYTES);
  }

  @Test
  void onlyFilesOfUploadsThatAreOverAreDeletedEarly() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    UUID owner = UUID.fromString("00000000-0000-4000-8000-000000000201");
    String late = createUpload(member);
    storage.put(objectKey(late), "image/jpeg", JPEG_BYTES);
    String checked = readyUpload(member, owner);
    jdbc.update("UPDATE upload_asset SET expires_at = now() - interval '1 minute'");
    String current = createUpload(member);
    storage.put(objectKey(current), "image/jpeg", JPEG_BYTES);
    String removed = createUpload(member);
    String sentLater = objectKey(removed);
    media.remove(owner, UUID.fromString(removed));
    storage.put(sentLater, "image/jpeg", JPEG_BYTES);

    org.assertj.core.api.Assertions.assertThat(media.deleteUnfinishedUploads(Instant.now()))
        .isEqualTo(2);

    org.assertj.core.api.Assertions.assertThat(storage.keys(""))
        .containsExactlyInAnyOrder(objectKey(checked), objectKey(current));
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForList("SELECT id FROM upload_asset", UUID.class))
        .containsExactlyInAnyOrder(UUID.fromString(checked), UUID.fromString(current));
  }

  @Test
  void attachmentsArePublicExactlyWhenTheirPublicationIsVisible() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    Cookie viewer = login("demo-member-2@townpet.local");
    String publicationId = createPublication(author);
    String path = "/api/v1/publications/" + publicationId + "/attachments";

    String assetId = createUpload(author);
    storage.put(objectKey(assetId), "image/jpeg", JPEG_BYTES);
    UUID authorId =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT owner_member_id FROM upload_asset WHERE id = ?",
                UUID.class,
                UUID.fromString(assetId)));
    media.finalizeUpload(authorId, UUID.fromString(assetId), CHECKSUM);
    mockMvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    media.attachToPublication(
        authorId, UUID.fromString(assetId), UUID.fromString(publicationId));

    mockMvc
        .perform(get(path))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(assetId))
        .andExpect(jsonPath("$[0].contentType").value("image/jpeg"))
        .andExpect(jsonPath("$[0].byteSize").value(JPEG_BYTES.length))
        .andExpect(
            jsonPath("$[0].url")
                .value(org.hamcrest.Matchers.startsWith("http://local-object-storage.test/")))
        .andExpect(jsonPath("$[0].ownerMemberId").doesNotExist())
        .andExpect(jsonPath("$[0].objectKey").doesNotExist());
    mockMvc.perform(get(path).cookie(viewer)).andExpect(status().isOk());
    String shareImage = "/api/v1/publications/" + publicationId + "/share-image";
    mockMvc
        .perform(get("/posts/" + publicationId))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString(
                        "og:image\" content=\"https://townpet.cloud" + shareImage)));
    mockMvc
        .perform(get(shareImage))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    org.hamcrest.Matchers.startsWith("http://local-object-storage.test/")));

    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        UUID.fromString("00000000-0000-4000-8000-000000000202"),
        authorId);
    mockMvc
        .perform(get(path).cookie(viewer))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("MEDIA_PUBLICATION_NOT_FOUND"));

    jdbc.update(
        "UPDATE publication SET lifecycle = 'DELETED' WHERE id = ?",
        UUID.fromString(publicationId));
    mockMvc.perform(get(shareImage)).andExpect(status().isNotFound());
    mockMvc.perform(get(path)).andExpect(status().isNotFound());
    mockMvc.perform(get(path).cookie(author)).andExpect(status().isNotFound());
  }

  @Test
  void aPhotoThatTellsWhereItWasTakenIsRefusedAndDeleted() throws Exception {
    Cookie member = login("demo-member-1@townpet.local");
    byte[] xmp = "<exif:GPSLatitude>37,33N".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    byte[] photo = java.util.Arrays.copyOf(JPEG_BYTES, JPEG_BYTES.length + xmp.length);
    System.arraycopy(xmp, 0, photo, JPEG_BYTES.length, xmp.length);
    String assetId = createUpload(member);
    jdbc.update(
        "UPDATE upload_asset SET checksum_sha256 = ?, byte_size = ? WHERE id = ?",
        checksum(photo),
        photo.length,
        UUID.fromString(assetId));
    storage.put(objectKey(assetId), "image/jpeg", photo);

    mockMvc
        .perform(
            post("/api/v1/media/uploads/{assetId}/finalize", assetId)
                .cookie(member)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checksumSha256\":\"" + checksum(photo) + "\"}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("MEDIA_PHOTO_LOCATION"));
    org.assertj.core.api.Assertions.assertThat(storage.inspect(objectKey(assetId))).isEmpty();
  }

  @Test
  void aPdfOpensThroughAnAddressThatDoesNotExpire() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    Cookie blocked = login("demo-member-2@townpet.local");
    UUID post = UUID.fromString(createPublication(author));
    UUID asset = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO upload_asset (id, owner_member_id, object_key, checksum_sha256, content_type,"
            + " byte_size, status, publication_id, expires_at, created_at, updated_at)"
            + " VALUES (?, '00000000-0000-4000-8000-000000000201', 'uploads/pdf', ?,"
            + " 'application/pdf', 10, 'ATTACHED', ?, now(), now(), now())",
        asset,
        CHECKSUM,
        post);
    String list = "/api/v1/publications/" + post + "/attachments";
    String address = list + "/" + asset;

    mockMvc.perform(get(list)).andExpect(jsonPath("$[0].url").value(address));
    mockMvc
        .perform(get(address))
        .andExpect(status().isFound())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(header().string("Location", "http://local-object-storage.test/uploads/pdf"));
    mockMvc.perform(get(list + "/" + UUID.randomUUID())).andExpect(status().isNotFound());

    jdbc.update(
        "INSERT INTO relationship_block (id, blocker_member_id, blocked_member_id, created_at)"
            + " VALUES (gen_random_uuid(), '00000000-0000-4000-8000-000000000201',"
            + " '00000000-0000-4000-8000-000000000202', now()) ON CONFLICT DO NOTHING");
    mockMvc.perform(get(address).cookie(blocked)).andExpect(status().isNotFound());
    jdbc.update(
        "DELETE FROM relationship_block"
            + " WHERE blocker_member_id = '00000000-0000-4000-8000-000000000201'");
  }

  @Test
  void photosOfAListingAreAsPublicAsTheListing() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    Cookie other = login("demo-member-2@townpet.local");
    UUID authorId = UUID.fromString("00000000-0000-4000-8000-000000000201");
    UUID listing = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, title, description)"
            + " VALUES (?, ?, 'SHARE', '나눔', '설명')",
        listing,
        authorId);
    String path = "/api/v1/contents/MARKETPLACE/" + listing;
    String target = "/attachments/contents/MARKETPLACE/" + listing;

    String first = readyUpload(author, authorId);
    mockMvc
        .perform(post("/api/v1/media/uploads/" + first + target).cookie(author).with(csrf()))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/media/uploads/"
                    + readyUpload(other, UUID.fromString("00000000-0000-4000-8000-000000000202"))
                    + target)
                .cookie(other)
                .with(csrf()))
        .andExpect(status().isForbidden());
    for (int more = 1; more < MediaService.MAX_ATTACHMENTS; more++) {
      mockMvc
          .perform(
              post("/api/v1/media/uploads/" + readyUpload(author, authorId) + target)
                  .cookie(author)
                  .with(csrf()))
          .andExpect(status().isOk());
    }
    mockMvc
        .perform(
            post("/api/v1/media/uploads/" + readyUpload(author, authorId) + target)
                .cookie(author)
                .with(csrf()))
        .andExpect(status().isConflict());

    mockMvc
        .perform(get(path + "/attachments"))
        .andExpect(jsonPath("$.length()").value(5))
        .andExpect(jsonPath("$[0].id").value(first));
    mockMvc.perform(get(path + "/share-image")).andExpect(status().isFound());
    mockMvc
        .perform(get("/api/v1/marketplace/listings"))
        .andExpect(
            jsonPath("$.items[?(@.id == '" + listing + "')].imageUrl")
                .value(path + "/share-image?size=small"));
    mockMvc
        .perform(get("/api/v1/discovery"))
        .andExpect(
            jsonPath("$.items[?(@.id == '" + listing + "')].imageUrl")
                .value(path + "/share-image?size=small"));

    String key = objectKey(first);
    mockMvc
        .perform(delete("/api/v1/media/uploads/" + first).cookie(other).with(csrf()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(delete("/api/v1/media/uploads/" + first).cookie(author).with(csrf()))
        .andExpect(status().isNoContent());
    org.assertj.core.api.Assertions.assertThat(storage.inspect(key)).isEmpty();
    mockMvc.perform(get(path + "/attachments")).andExpect(jsonPath("$.length()").value(4));

    jdbc.update("UPDATE market_listing SET hidden_at = now() WHERE id = ?", listing);
    mockMvc.perform(get(path + "/attachments")).andExpect(status().isNotFound());
    mockMvc.perform(get(path + "/share-image")).andExpect(status().isNotFound());
    mockMvc
        .perform(get(path + "/attachments").cookie(author))
        .andExpect(status().isNotFound());
  }

  @Test
  void aListGetsTheSmallVersionOfAPhoto() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    UUID authorId = UUID.fromString("00000000-0000-4000-8000-000000000201");
    UUID post = UUID.fromString(createPublication(author));
    String photo = readyUpload(author, authorId, jpeg(1600, 1200));
    media.attachToPublication(authorId, UUID.fromString(photo), post);
    String address = "/api/v1/publications/" + post + "/share-image";

    String small = java.util.List.copyOf(storage.keys("thumbs/")).getFirst();
    mockMvc
        .perform(get(address + "?size=small"))
        .andExpect(header().string("Location", "http://local-object-storage.test/" + small));
    mockMvc
        .perform(get(address))
        .andExpect(
            header().string("Location", "http://local-object-storage.test/" + objectKey(photo)));
    org.assertj.core.api.Assertions.assertThat(storage.inspect(small).orElseThrow().imageDimensions())
        .isEqualTo(new MediaImageDimensions.ImageDimensions(160, 120));

    // A photo from before the small versions.
    jdbc.update("UPDATE upload_asset SET thumbnail_key = NULL");
    mockMvc
        .perform(get(address + "?size=small"))
        .andExpect(
            header().string("Location", "http://local-object-storage.test/" + objectKey(photo)));
  }

  @Test
  void theSmallVersionIsDeletedWithThePhoto() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    UUID authorId = UUID.fromString("00000000-0000-4000-8000-000000000201");
    UUID post = UUID.fromString(createPublication(author));
    byte[] photo = jpeg(400, 300);

    media.remove(authorId, UUID.fromString(readyUpload(author, authorId, photo)));
    org.assertj.core.api.Assertions.assertThat(storage.keys("")).isEmpty();

    media.attachToPublication(
        authorId, UUID.fromString(readyUpload(author, authorId, photo)), post);
    org.assertj.core.api.Assertions.assertThat(storage.keys("")).hasSize(2);
    media.deleteAttached(java.util.List.of(post));
    org.assertj.core.api.Assertions.assertThat(storage.keys("")).isEmpty();

    readyUpload(author, authorId, photo);
    media.cleanupExpiredUploads(Instant.now().plusSeconds(3600));
    org.assertj.core.api.Assertions.assertThat(storage.keys("")).isEmpty();
  }

  private String readyUpload(Cookie session, UUID ownerId) throws Exception {
    return readyUpload(session, ownerId, JPEG_BYTES);
  }

  private String readyUpload(Cookie session, UUID ownerId, byte[] photo) throws Exception {
    String assetId = createUpload(session);
    jdbc.update(
        "UPDATE upload_asset SET checksum_sha256 = ?, byte_size = ? WHERE id = ?",
        checksum(photo),
        photo.length,
        UUID.fromString(assetId));
    storage.put(objectKey(assetId), "image/jpeg", photo);
    media.finalizeUpload(ownerId, UUID.fromString(assetId), checksum(photo));
    return assetId;
  }

  @Test
  void photosOfADeletedPostNoLongerFillTheStorage() throws Exception {
    Cookie member = login("demo-member-3@townpet.local");
    UUID owner =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE email = 'demo-member-3@townpet.local'",
            UUID.class);
    UUID post = UUID.fromString(createPublication(member));
    jdbc.update(
        "INSERT INTO upload_asset (id, owner_member_id, object_key, checksum_sha256, content_type,"
            + " byte_size, status, publication_id, expires_at, created_at, updated_at)"
            + " SELECT gen_random_uuid(), ?, 'uploads/full/' || n, ?, 'image/png', 10485760,"
            + " 'ATTACHED', ?, now(), now(), now() FROM generate_series(1, 10) n",
        owner,
        CHECKSUM,
        post);
    requestUpload(member)
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("MEDIA_STORAGE_LIMIT"));

    jdbc.update("UPDATE publication SET lifecycle = 'DELETED' WHERE id = ?", post);
    requestUpload(member).andExpect(status().isOk());
  }

  private org.springframework.test.web.servlet.ResultActions requestUpload(Cookie member)
      throws Exception {
    return mockMvc.perform(
        post("/api/v1/media/uploads")
            .cookie(member)
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"checksumSha256\":\""
                    + CHECKSUM
                    + "\",\"contentType\":\"image/png\",\"byteSize\":68}"));
  }

  @Test
  void uploadCreationIsLimitedPerMemberPerUtcDay() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");

    for (int attempt = 0; attempt < MediaService.MAX_UPLOADS_PER_UTC_DAY; attempt++) {
      createUpload(author);
    }
    // Deleting them does not give new ones.
    jdbc.update("DELETE FROM upload_asset WHERE status = 'UPLOADING'");

    mockMvc
        .perform(
            post("/api/v1/media/uploads")
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"checksumSha256\":\""
                        + CHECKSUM
                        + "\",\"contentType\":\"image/jpeg\",\"byteSize\":"
                        + JPEG_BYTES.length
                        + "}"))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("MEDIA_DAILY_LIMIT"));
  }

  @Test
  void uploadMustFinalizeBeforeAuthorCanAttachItToAnActivePublication() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    Cookie other = login("demo-member-2@townpet.local");
    String publicationId = createPublication(author);
    String assetId = createUpload(author);
    storage.put(objectKey(assetId), "image/jpeg", JPEG_BYTES);

    mockMvc
        .perform(
            post(
                    "/api/v1/media/uploads/{assetId}/attachments/publications/{publicationId}",
                    assetId,
                    publicationId)
                .cookie(author)
                .with(csrf()))
        .andExpect(status().isConflict());
    mockMvc
        .perform(
            post("/api/v1/media/uploads/{assetId}/finalize", assetId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checksumSha256\":\"bad\"}"))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            post("/api/v1/media/uploads/{assetId}/finalize", assetId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checksumSha256\":\"" + CHECKSUM + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"));
    mockMvc
        .perform(
            post(
                    "/api/v1/media/uploads/{assetId}/attachments/publications/{publicationId}",
                    assetId,
                    publicationId)
                .cookie(other)
                .with(csrf()))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            post(
                    "/api/v1/media/uploads/{assetId}/attachments/publications/{publicationId}",
                    assetId,
                    publicationId)
                .cookie(author)
                .with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ATTACHED"))
        .andExpect(jsonPath("$.publicationId").value(publicationId));
    mockMvc
        .perform(get("/api/v1/media/uploads/{assetId}/url", assetId).cookie(author))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.url")
                .value(org.hamcrest.Matchers.startsWith("http://local-object-storage.test/")));
    mockMvc
        .perform(get("/api/v1/media/uploads/{assetId}/url", assetId).cookie(other))
        .andExpect(status().isNotFound());
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM upload_asset WHERE status = 'ATTACHED'", Integer.class))
        .isEqualTo(1);

    String expiredAssetId = createUpload(author);
    storage.put(objectKey(expiredAssetId), "image/jpeg", JPEG_BYTES);
    jdbc.update(
        "UPDATE upload_asset SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id = ?",
        UUID.fromString(expiredAssetId));
    mockMvc
        .perform(
            post("/api/v1/media/uploads/{assetId}/finalize", expiredAssetId)
                .cookie(author)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"checksumSha256\":\"" + CHECKSUM + "\"}"))
        .andExpect(status().isConflict());
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT status FROM upload_asset WHERE id = ?",
                String.class,
                UUID.fromString(expiredAssetId)))
        .isEqualTo("UPLOADING");
    org.assertj.core.api.Assertions.assertThat(
            media.cleanupExpiredUploads(Instant.now()).deletedCount())
        .isEqualTo(1);
    org.assertj.core.api.Assertions.assertThat(
            media.cleanupExpiredUploads(Instant.now()).deletedCount())
        .isZero();
    org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM upload_asset WHERE id = ?",
                Integer.class,
                UUID.fromString(expiredAssetId)))
        .isZero();
  }

  @Test
  void moderatorCanAuditThenDeleteExpiredUploads() throws Exception {
    Cookie author = login("demo-member-1@townpet.local");
    String assetId = createUpload(author);
    String key = objectKey(assetId);
    storage.put(key, "image/jpeg", JPEG_BYTES);
    jdbc.update(
        "UPDATE upload_asset SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id = ?",
        UUID.fromString(assetId));

    jdbc.update(
        "UPDATE identity_credential SET password_hash = (SELECT password_hash FROM"
            + " identity_credential WHERE email = ?) WHERE email = ?",
        "demo-member-1@townpet.local",
        "demo-moderator@townpet.local");
    Cookie moderator = login("demo-moderator@townpet.local");
    moderator = MfaTestSupport.completeEnrollment(mockMvc, moderator);
    mockMvc
        .perform(
            post("/api/v1/operations/media/uploads/cleanup")
                .param("dryRun", "true")
                .cookie(moderator)
                .with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.candidateCount").value(1))
        .andExpect(jsonPath("$.deletedCount").value(0));
    org.assertj.core.api.Assertions.assertThat(storage.inspect(key)).isPresent();

    mockMvc
        .perform(
            post("/api/v1/operations/media/uploads/cleanup")
                .param("dryRun", "false")
                .cookie(moderator)
                .with(csrf()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.candidateCount").value(1))
        .andExpect(jsonPath("$.deletedCount").value(1));
    org.assertj.core.api.Assertions.assertThat(storage.inspect(key)).isEmpty();
  }

  @Test
  void aPhotoBeingAttachedIsNotDeleted() throws Exception {
    String assetId = createUpload(login("demo-member-1@townpet.local"));
    String key = objectKey(assetId);
    storage.put(key, "image/jpeg", JPEG_BYTES);
    jdbc.update(
        "UPDATE upload_asset SET status = 'READY', expires_at = now() - interval '1 minute'"
            + " WHERE id = ?",
        UUID.fromString(assetId));

    int deleted =
        java.util.Objects.requireNonNull(
            new TransactionTemplate(transactions)
                .execute(
                    status -> {
                      // The row that attaching writes, before that is committed.
                      jdbc.update(
                          "UPDATE upload_asset SET version = version + 1 WHERE id = ?",
                          UUID.fromString(assetId));
                      return CompletableFuture.supplyAsync(
                              () -> media.cleanupExpiredUploads(Instant.now()).deletedCount())
                          .orTimeout(20, TimeUnit.SECONDS)
                          .join();
                    }));

    org.assertj.core.api.Assertions.assertThat(deleted).isZero();
    org.assertj.core.api.Assertions.assertThat(storage.inspect(key)).isPresent();
    org.assertj.core.api.Assertions.assertThat(
            media.cleanupExpiredUploads(Instant.now()).deletedCount())
        .isEqualTo(1);
    org.assertj.core.api.Assertions.assertThat(storage.inspect(key)).isEmpty();
  }

  private String createUpload(Cookie session) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/media/uploads")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"checksumSha256\":\""
                            + CHECKSUM
                            + "\",\"contentType\":\"image/jpeg\",\"byteSize\":"
                            + JPEG_BYTES.length
                            + "}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UPLOADING"))
            .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
  }

  private static byte[] jpeg(int width, int height) {
    try {
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new ExceptionInInitializerError(exception);
    }
  }

  private static String checksum(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (java.security.NoSuchAlgorithmException exception) {
      throw new ExceptionInInitializerError(exception);
    }
  }

  private String objectKey(String assetId) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT object_key FROM upload_asset WHERE id = ?",
            String.class,
            UUID.fromString(assetId)));
  }

  private String createPublication(Cookie session) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/publications")
                    .cookie(session)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\":\"media\",\"body\":\"body\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return new com.fasterxml.jackson.databind.ObjectMapper()
        .readTree(result.getResponse().getContentAsString())
        .path("id")
        .asText();
  }

  private Cookie login(String email) throws Exception {
    MvcResult result =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"townpet-demo-123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    return Objects.requireNonNull(result.getResponse().getCookie("SESSION"));
  }
}
