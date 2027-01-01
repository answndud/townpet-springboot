package com.townpet.relationship;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@PostgresSpringTest
class ContactMemoTest {
  private static final String PHONE = "010-0000-0000";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired ContactMemos memos;

  enum Agreement {
    CARE("care_assignment", "status = 'COMPLETED'"),
    VOLUNTEER("volunteer_application", "status = 'DECLINED'"),
    MARKETPLACE("market_listing", "status = 'COMPLETED'"),
    ADOPTION("adoption_listing", "status = 'ADOPTED'"),
    LOST_FOUND("lost_found_alert", "status = 'RESOLVED', resolution_outcome = 'o'");

    final String table;
    final String ended;

    Agreement(String table, String ended) {
      this.table = table;
      this.ended = ended;
    }
  }

  @ParameterizedTest
  @EnumSource
  void onlyTheTwoMembersOfAnAgreementShareTheNote(Agreement kind) throws Exception {
    UUID owner = member();
    UUID partner = member();
    String path = "/api/v1/contact-memos/" + kind + "/" + agree(kind, owner, partner);

    as(owner, get(path), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.body").value(""))
        .andExpect(jsonPath("$.version").value(0));
    write(owner, path, PHONE, 0).andExpect(status().isOk());
    as(partner, get(path), "")
        .andExpect(jsonPath("$.body").value(PHONE))
        .andExpect(jsonPath("$.writtenByMe").value(false));
    write(partner, path, PHONE + " 정문 앞", 1).andExpect(status().isOk());
    write(owner, path, "늦게 저장", 1).andExpect(status().isConflict());
    as(owner, get(path), "").andExpect(jsonPath("$.body").value(PHONE + " 정문 앞"));

    UUID stranger = member();
    as(stranger, get(path), "").andExpect(status().isNotFound());
    write(stranger, path, "끼어들기", 2).andExpect(status().isNotFound());
    mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
    // The other member is told that the note changed, but no copy of it is made.
    assertThat(count("event_publication WHERE serialized_event LIKE ?", "%연락 메모가 바뀌%"))
        .isPositive();
    assertThat(count("event_publication WHERE serialized_event LIKE ?", "%" + PHONE + "%"))
        .isZero();

    jdbc.update(
        "UPDATE " + kind.table + " SET " + kind.ended + " WHERE id = CAST(? AS uuid)", id(path));
    as(owner, get(path), "").andExpect(status().isNotFound());
    as(partner, get(path), "").andExpect(status().isNotFound());
    memos.deleteEnded();
    assertThat(stored(path)).isZero();
  }

  @Test
  void aLaterBuyerNeverSeesWhatTheEarlierOneShared() throws Exception {
    UUID seller = member();
    UUID first = member();
    UUID second = member();
    UUID listing = agree(Agreement.MARKETPLACE, seller, first);
    String path = "/api/v1/contact-memos/MARKETPLACE/" + listing;
    write(first, path, PHONE, 0).andExpect(status().isOk());

    changeStatus(seller, listing, "AVAILABLE", null, 1).andExpect(status().isOk());
    comment(second, listing);
    changeStatus(seller, listing, "RESERVED", second, 2).andExpect(status().isOk());

    as(first, get(path), "").andExpect(status().isNotFound());
    as(second, get(path), "").andExpect(jsonPath("$.body").value(""));
    write(second, path, "새 메모", 0).andExpect(status().isOk());
    as(seller, get(path), "").andExpect(jsonPath("$.body").value("새 메모"));
  }

  @Test
  void theBuyerHearsHowTheTradeEndsAndCanStepBack() throws Exception {
    UUID seller = member();
    UUID buyer = member();
    UUID listing = agree(Agreement.MARKETPLACE, seller, buyer);
    String path = "/api/v1/marketplace/listings/" + listing;

    as(member(), delete(path + "/reservation"), "").andExpect(status().isConflict());
    as(buyer, get(path), "").andExpect(jsonPath("$.viewerIsBuyer").value(true));
    as(buyer, delete(path + "/reservation"), "").andExpect(status().isNoContent());
    as(buyer, get(path), "")
        .andExpect(jsonPath("$.status").value("AVAILABLE"))
        .andExpect(jsonPath("$.viewerIsBuyer").value(false));

    changeStatus(seller, listing, "RESERVED", buyer, 2).andExpect(status().isOk());
    changeStatus(seller, listing, "COMPLETED", null, 3).andExpect(status().isOk());
    as(buyer, get(path), "").andExpect(jsonPath("$.status").value("COMPLETED"));
    as(member(), get(path), "").andExpect(status().isNotFound());
    as(buyer, get("/api/v1/members/me/activity?joined=true"), "")
        .andExpect(jsonPath("$.items[0].targetPath").value("/marketplace/" + listing));

    assertThat(titlesFor(seller, listing)).contains("거래 상대가 예약을 그만두었습니다");
    assertThat(titlesFor(buyer, listing))
        .containsExactly("거래 상대로 정해졌습니다", "거래 상대로 정해졌습니다", "거래가 완료되었습니다");
  }

  private List<String> titlesFor(UUID member, UUID listing) throws InterruptedException {
    SentNotifications.of(jdbc, "/marketplace/" + listing);
    return jdbc.queryForList(
        "SELECT title FROM notification WHERE recipient_member_id = ? AND target_path = ?"
            + " ORDER BY created_at, id",
        String.class,
        member,
        "/marketplace/" + listing);
  }

  @Test
  void onlyAMemberWhoCommentedCanBeChosenAsTheBuyer() throws Exception {
    UUID seller = member();
    UUID commenter = member();
    UUID listing = listing(seller);
    comment(commenter, listing);
    String buyers = "/api/v1/marketplace/listings/" + listing + "/possible-buyers";

    as(seller, get(buyers), "")
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(commenter.toString()));
    as(commenter, get(buyers), "").andExpect(status().isForbidden());
    changeStatus(seller, listing, "RESERVED", member(), 0)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MARKETPLACE_BUYER"));
    changeStatus(seller, listing, "RESERVED", null, 0).andExpect(status().isOk());
    as(seller, get("/api/v1/contact-memos/MARKETPLACE/" + listing), "")
        .andExpect(status().isNotFound());
  }

  @ParameterizedTest
  @EnumSource(names = {"ADOPTION", "LOST_FOUND"})
  void onlyTheAuthorPicksACommenterAndEitherOfThemEndsIt(Agreement kind) throws Exception {
    UUID owner = member();
    UUID first = member();
    UUID second = member();
    UUID id = agree(kind, owner, first);
    String memo = "/api/v1/contact-memos/" + kind + "/" + id;
    write(first, memo, PHONE, 0).andExpect(status().isOk());

    as(first, get(partners(kind, id)), "").andExpect(status().isNotFound());
    choose(first, kind, id, first).andExpect(status().isNotFound());
    choose(owner, kind, id, second)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CONTACT_PARTNER"));
    as(second, delete(partners(kind, id)), "").andExpect(status().isNotFound());

    comment(second, kind, id);
    as(owner, get(partners(kind, id)), "").andExpect(jsonPath("$.length()").value(2));
    choose(owner, kind, id, second).andExpect(status().isNoContent());
    as(first, get(memo), "").andExpect(status().isNotFound());
    as(second, get(memo), "").andExpect(jsonPath("$.body").value(""));

    as(second, delete(partners(kind, id)), "").andExpect(status().isNoContent());
    as(owner, get(memo), "").andExpect(status().isNotFound());

    // Closing the post ends it for good, so that opening it again does not bring the note back.
    choose(owner, kind, id, first).andExpect(status().isNoContent());
    if (kind == Agreement.ADOPTION) {
      String status = "/api/v1/adoptions/" + id + "/status";
      as(owner, patch(status), "{\"status\":\"ADOPTED\",\"version\":0}").andExpect(status().isOk());
      as(owner, patch(status), "{\"status\":\"OPEN\",\"version\":1}").andExpect(status().isOk());
    } else {
      String status = "/api/v1/lost-found/alerts/" + id + "/status";
      as(owner, patch(status), "{\"status\":\"CLOSED\",\"closeReason\":\"c\"}")
          .andExpect(status().isOk());
      as(owner, patch(status), "{\"status\":\"ACTIVE\",\"reopenReason\":\"r\"}")
          .andExpect(status().isOk());
    }
    as(first, get(memo), "").andExpect(status().isNotFound());
  }

  @Test
  void aBlockClosesTheNoteAndOldNotesAreRemoved() throws Exception {
    UUID owner = member();
    UUID partner = member();
    String path = "/api/v1/contact-memos/CARE/" + agree(Agreement.CARE, owner, partner);
    write(owner, path, PHONE, 0).andExpect(status().isOk());
    memos.deleteEnded();
    assertThat(stored(path)).isOne();

    jdbc.update(
        "INSERT INTO relationship_block VALUES (gen_random_uuid(), ?, ?, now())", owner, partner);
    as(owner, get(path), "").andExpect(status().isNotFound());
    write(partner, path, "계속 연락", 1).andExpect(status().isNotFound());

    jdbc.update(
        "UPDATE contact_memo SET updated_at = now() - interval '91 days'"
            + " WHERE agreement_id = CAST(? AS uuid)",
        id(path));
    memos.deleteEnded();
    assertThat(stored(path)).isZero();
  }

  /** Makes the agreement through the endpoints that members use. */
  private UUID agree(Agreement kind, UUID owner, UUID partner) throws Exception {
    UUID post = UUID.randomUUID();
    return switch (kind) {
      case CARE -> {
        jdbc.update(
            "INSERT INTO care_request (id, requester_member_id, title, description, location,"
                + " starts_at, ends_at, status, created_at, updated_at)"
                + " VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())",
            post,
            owner);
        String base = "/api/v1/care/requests/" + post + "/applications";
        String application = read(as(partner, post(base), "{\"message\":\"m\"}"), "$.id");
        yield UUID.fromString(
            read(
                as(owner, post(base + "/" + application + "/accept"), "{\"version\":0}"), "$.id"));
      }
      case VOLUNTEER -> {
        jdbc.update(
            "INSERT INTO volunteer_opportunity (id, publisher_member_id, title, description,"
                + " organization, location, starts_at, capacity, status)"
                + " VALUES (?, ?, 't', 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN')",
            post,
            owner);
        String base = "/api/v1/volunteer/" + post + "/applications";
        as(partner, post(base), "{\"message\":\"m\"}").andExpect(status().isCreated());
        String application = read(as(owner, get(base), ""), "$[0].id");
        as(partner, get("/api/v1/contact-memos/VOLUNTEER/" + application), "")
            .andExpect(status().isNotFound());
        as(owner, patch(base + "/" + application), "{\"status\":\"ACCEPTED\"}")
            .andExpect(status().isOk());
        yield UUID.fromString(application);
      }
      case MARKETPLACE -> {
        UUID listing = listing(owner);
        comment(partner, listing);
        changeStatus(owner, listing, "RESERVED", partner, 0).andExpect(status().isOk());
        yield listing;
      }
      case ADOPTION, LOST_FOUND -> {
        UUID id = contactPost(kind, owner);
        comment(partner, kind, id);
        choose(owner, kind, id, partner).andExpect(status().isNoContent());
        yield id;
      }
    };
  }

  private UUID listing(UUID seller) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO market_listing (id, owner_member_id, kind, title, description, price_krw)"
            + " VALUES (?, ?, 'SELL', 't', 'd', 1000)",
        id,
        seller);
    return id;
  }

  private UUID contactPost(Agreement kind, UUID owner) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        kind == Agreement.ADOPTION
            ? "INSERT INTO adoption_listing (id, publisher_member_id, title, description, species)"
                + " VALUES (?, ?, 't', 'd', 'DOG')"
            : "INSERT INTO lost_found_alert (id, reporter_member_id, kind, title, description,"
                + " last_seen_at, neighborhood_id) VALUES (?, ?, 'LOST', 't', 'd', now(),"
                + " (SELECT id FROM neighborhood ORDER BY id LIMIT 1))",
        id,
        owner);
    return id;
  }

  private ResultActions choose(UUID owner, Agreement kind, UUID id, UUID member) throws Exception {
    return as(owner, put(partners(kind, id)), "{\"memberId\":\"" + member + "\"}");
  }

  private static String partners(Agreement kind, UUID id) {
    return "/api/v1/contact-partners/" + kind + "/" + id;
  }

  private void comment(UUID member, UUID listing) throws Exception {
    comment(member, Agreement.MARKETPLACE, listing);
  }

  private void comment(UUID member, Agreement kind, UUID id) throws Exception {
    as(member, post("/api/v1/contents/" + kind + "/" + id + "/comments"), "{\"body\":\"살게요\"}")
        .andExpect(status().isCreated());
  }

  private ResultActions changeStatus(
      UUID seller, UUID listing, String status, @Nullable UUID buyer, long version)
      throws Exception {
    return as(
        seller,
        patch("/api/v1/marketplace/listings/" + listing + "/status"),
        "{\"status\":\"%s\",\"buyerMemberId\":%s,\"version\":%d}"
            .formatted(status, buyer == null ? "null" : "\"" + buyer + "\"", version));
  }

  private ResultActions write(UUID member, String path, String body, long version)
      throws Exception {
    return as(member, put(path), "{\"body\":\"%s\",\"version\":%d}".formatted(body, version));
  }

  private ResultActions as(UUID member, MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static String read(ResultActions result, String path) throws Exception {
    return JsonPath.read(
        result
            .andExpect(status().is2xxSuccessful())
            .andReturn()
            .getResponse()
            .getContentAsString(),
        path);
  }

  private static String id(String path) {
    return path.substring(path.lastIndexOf('/') + 1);
  }

  private int stored(String path) {
    return count("contact_memo WHERE agreement_id = CAST(? AS uuid)", id(path));
  }

  private int count(String from, String value) {
    Integer count = jdbc.queryForObject("SELECT count(*) FROM " + from, Integer.class, value);
    return count == null ? 0 : count;
  }

  private UUID member() {
    UUID id = UUID.randomUUID();
    String name = "m" + id.toString().substring(0, 12);
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname) VALUES (?, ?, ?)",
        id,
        name + "@example.com",
        name);
    return id;
  }
}
