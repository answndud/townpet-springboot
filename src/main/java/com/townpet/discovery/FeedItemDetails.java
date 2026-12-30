package com.townpet.discovery;

import com.townpet.media.api.PostPictures;
import com.townpet.member.api.MemberDirectory;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Loads what a list row shows beside its title, with one lookup per page instead of per row. */
@Component
class FeedItemDetails {
  private static final Table<?> PUBLICATION = DSL.table(DSL.name("publication")).as("p");
  private static final Table<?> COMMENT = DSL.table(DSL.name("engagement_comment")).as("c");
  private static final Table<?> LIKES = DSL.table(DSL.name("engagement_like_count")).as("l");
  private static final Table<?> METRIC = DSL.table(DSL.name("publication_metric")).as("m");
  private static final Field<UUID> ID = DSL.field(DSL.name("p", "id"), UUID.class);
  private static final Field<Long> LIKE_COUNT =
      DSL.coalesce(DSL.field(DSL.name("l", "like_count"), Long.class), DSL.inline(0L));
  private static final Field<Long> VIEW_COUNT =
      DSL.coalesce(DSL.field(DSL.name("m", "view_count"), Long.class), DSL.inline(0L));
  private static final Field<Long> COMMENT_COUNT =
      DSL.field(
          DSL.select(DSL.count().cast(Long.class))
              .from(COMMENT)
              .where(DSL.field(DSL.name("c", "publication_id"), UUID.class).eq(ID))
              .and(DSL.field(DSL.name("c", "lifecycle"), String.class).eq(DSL.inline("ACTIVE"))));

  private final DSLContext query;
  private final MemberDirectory members;
  private final PostPictures pictures;

  FeedItemDetails(DSLContext query, MemberDirectory members, PostPictures pictures) {
    this.pictures = pictures;
    this.query = query;
    this.members = members;
  }

  @Transactional(readOnly = true)
  Lookup load(List<CommunityFeed.Item> items) {
    return new Lookup(
        members.nicknames(
            items.stream()
                .flatMap(item -> Stream.ofNullable(item.authorId()))
                .collect(Collectors.toSet())),
        counts(
            items.stream()
                .filter(item -> item.itemKind().equals("PUBLICATION"))
                .map(CommunityFeed.Item::sourceId)
                .toList()),
        contentComments(
            items.stream()
                .filter(item -> !item.itemKind().equals("PUBLICATION"))
                .map(CommunityFeed.Item::sourceId)
                .toList()),
        pictures.addresses(items.stream().map(CommunityFeed.Item::sourceId).toList()));
  }

  /** Comments on listings, adoptions and the other posts that are not publications. */
  private Map<UUID, Long> contentComments(Collection<UUID> contentIds) {
    if (contentIds.isEmpty()) return Map.of();
    Field<UUID> contentId = DSL.field(DSL.name("c", "content_id"), UUID.class);
    Field<Long> count = DSL.count().cast(Long.class);
    return query
        .select(contentId, count)
        .from(COMMENT)
        .where(contentId.in(contentIds))
        .and(DSL.field(DSL.name("c", "lifecycle"), String.class).eq(DSL.inline("ACTIVE")))
        .groupBy(contentId)
        .fetchMap(
            record -> Objects.requireNonNull(record.value1()),
            record -> Objects.requireNonNull(record.value2()));
  }

  @Transactional(readOnly = true)
  Map<UUID, Counts> counts(Collection<UUID> publicationIds) {
    if (publicationIds.isEmpty()) return Map.of();
    return query
        .select(ID, COMMENT_COUNT, VIEW_COUNT, LIKE_COUNT)
        .from(PUBLICATION)
        .leftJoin(LIKES)
        .on(DSL.field(DSL.name("l", "publication_id"), UUID.class).eq(ID))
        .leftJoin(METRIC)
        .on(DSL.field(DSL.name("m", "publication_id"), UUID.class).eq(ID))
        .where(ID.in(publicationIds))
        .fetchMap(
            record -> Objects.requireNonNull(record.value1()),
            record -> new Counts(record.value2(), record.value3(), record.value4()));
  }

  record Counts(long comments, long views, long likes) {}

  /** Views and likes are null for items that are not publications: those have neither. */
  record Lookup(
      Map<UUID, String> nicknames,
      Map<UUID, Counts> counts,
      Map<UUID, Long> contentComments,
      Map<UUID, String> pictures) {
    @Nullable String nickname(CommunityFeed.Item item) {
      UUID authorId = item.authorId();
      return authorId == null ? null : nicknames.get(authorId);
    }

    @Nullable String picture(CommunityFeed.Item item) {
      return pictures.get(item.sourceId());
    }

    @Nullable Long comments(CommunityFeed.Item item) {
      Counts found = counts.get(item.sourceId());
      return found == null ? contentComments.get(item.sourceId()) : Long.valueOf(found.comments());
    }

    @Nullable Long views(CommunityFeed.Item item) {
      Counts found = counts.get(item.sourceId());
      return found == null ? null : found.views();
    }

    @Nullable Long likes(CommunityFeed.Item item) {
      Counts found = counts.get(item.sourceId());
      return found == null ? item.recommendationCount() : Long.valueOf(found.likes());
    }
  }
}
