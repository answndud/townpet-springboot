package com.townpet.discovery;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lists the public posts for search engines; the fixed pages are in the frontend's sitemap.xml.
 *
 * <p>Guest posts are left out: anyone can write one, so advertisements would be listed too.
 */
@RestController
class PostSitemapController {
  /** A sitemap may hold at most 50,000 addresses. */
  private static final int MAX_ADDRESSES = 10_000;

  private final JdbcTemplate jdbc;

  PostSitemapController(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @GetMapping(value = "/sitemap-posts.xml", produces = MediaType.APPLICATION_XML_VALUE)
  String posts() {
    StringBuilder xml =
        new StringBuilder(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
            """);
    // Hospital reviews and volunteer work have no page of their own, so their path has no id.
    jdbc.query(
        """
        SELECT target_path, updated_at
        FROM townpet_public_feed_item
        WHERE target_path LIKE '/%/%'
          AND NOT (item_kind = 'PUBLICATION' AND author_member_id IS NULL)
        ORDER BY updated_at DESC
        LIMIT ?
        """,
        row -> {
          OffsetDateTime updatedAt = row.getObject("updated_at", OffsetDateTime.class);
          xml.append("  <url><loc>https://townpet.cloud")
              .append(row.getString("target_path"))
              .append("</loc><lastmod>")
              .append(updatedAt.toInstant().truncatedTo(ChronoUnit.SECONDS))
              .append("</lastmod></url>\n");
        },
        MAX_ADDRESSES);
    return xml.append("</urlset>\n").toString();
  }
}
