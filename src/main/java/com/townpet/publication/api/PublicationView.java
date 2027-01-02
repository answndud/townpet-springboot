package com.townpet.publication.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A full publication in the same shape as the publication detail response.
 *
 * @param authorId the member author, or {@code null} when a guest wrote the publication
 */
public record PublicationView(
    UUID id,
    String type,
    @Nullable UUID authorId,
    @Nullable String authorNickname,
    @Nullable String animalInterestCode,
    List<String> animalCommunityCodes,
    String title,
    String body,
    List<BodyStyle> bodyStyles,
    String lifecycle,
    Instant createdAt,
    Instant updatedAt,
    long version) {}
