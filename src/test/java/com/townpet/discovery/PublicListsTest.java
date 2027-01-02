package com.townpet.discovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.townpet.support.PostgresSpringTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** What the lists of every kind of post have in common. */
@PostgresSpringTest
class PublicListsTest {
  private static final UUID READER = UUID.fromString("00000000-0000-4000-8000-000000000201");
  private static final UUID AUTHOR = UUID.fromString("00000000-0000-4000-8000-000000000202");
  private static final UUID BLOCKED = UUID.fromString("00000000-0000-4000-8000-000000000203");

  // As JSON values.
  private static final String MAPO = "\"00000000-0000-4000-8000-000000000101\"";
  private static final String SEONGDONG = "\"00000000-0000-4000-8000-000000000102\"";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "/api/v1/marketplace/listings | market_listing (id, owner_member_id, kind, title, description, created_at) VALUES (?, ?, 'SHARE', ?, 'd', '2026-01-01Z')",
        "/api/v1/adoptions | adoption_listing (id, publisher_member_id, neighborhood_id, title, description, species, created_at) VALUES (?, ?, (SELECT id FROM neighborhood LIMIT 1), ?, 'd', 'DOG', '2026-01-01Z')",
        "/api/v1/lost-found/alerts | lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at, approx_location) VALUES (?, ?, 'LOST', ?, 'd', '2026-01-01Z', 'POINT(127 37)')",
        "/api/v1/hospital-reviews | hospital_review (id, author_member_id, hospital_name, address, rating, body, created_at) VALUES (?, ?, ?, 'a', 5, 'b', '2026-01-01Z')",
        "/api/v1/gatherings | gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, ?, 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
        "/api/v1/care/requests | care_request (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, ?, 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())",
        "/api/v1/volunteer | volunteer_opportunity (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status) VALUES (?, ?, ?, 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN')"
      })
  void everyPostOfOneMomentIsListedOnceAcrossPagesWithoutBlockedAuthors(String path, String insert)
      throws Exception {
    jdbc.update("DELETE FROM relationship_block WHERE blocker_member_id = ?", BLOCKED);
    jdbc.update(
        "INSERT INTO relationship_block VALUES (gen_random_uuid(), ?, ?, now())", BLOCKED, READER);
    List<String> open = new ArrayList<>();
    for (int i = 0; i < 5; i++) open.add(insert(insert, AUTHOR));
    String blocked = insert(insert, BLOCKED);

    assertThat(ids(path, READER)).containsAll(open).doesNotHaveDuplicates().doesNotContain(blocked);
    assertThat(ids(path, null)).containsAll(open).contains(blocked);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      value = {
        "/api/v1/marketplace/listings | PATCH | \"kind\":\"SHARE\"",
        "/api/v1/gatherings | PUT | \"location\":\"공원\",\"capacity\":5,\"startsAt\":\"2100-01-01T00:00:00Z\"",
        "/api/v1/care/requests | PUT | \"location\":\"공원\",\"startsAt\":\"2100-01-01T00:00:00Z\",\"endsAt\":\"2100-01-02T00:00:00Z\""
      })
  void aNeighborhoodIsOptionalAndNarrowsTheList(String path, String method, String fields)
      throws Exception {
    String none = id(write("POST", path, fields, "null").andExpect(status().isCreated()));
    String mapo = id(write("POST", path, fields, MAPO).andExpect(status().isCreated()));
    String seongdong = id(write("POST", path, fields, SEONGDONG).andExpect(status().isCreated()));
    write("POST", path, fields, "\"" + UUID.randomUUID() + "\"").andExpect(status().isBadRequest());

    String inMapo = path + "?neighborhoodId=" + MAPO.replace("\"", "");
    assertThat(ids(path, null)).contains(none, mapo, seongdong);
    assertThat(ids(inMapo, null)).containsExactly(mapo);
    mockMvc
        .perform(get(path + "/" + mapo))
        .andExpect(jsonPath("$.neighborhoodName").value("서울 마포구"));

    write(method, path + "/" + none, "\"version\":0," + fields, MAPO).andExpect(status().isOk());
    write(method, path + "/" + mapo, "\"version\":0," + fields, "null").andExpect(status().isOk());
    assertThat(ids(inMapo, null)).containsExactly(none);
  }

  private ResultActions write(String method, String path, String fields, String neighborhood)
      throws Exception {
    // One member may post only so often, so the care requests come from another one.
    UUID author = path.contains("/care/") ? READER : AUTHOR;
    return mockMvc.perform(
        request(HttpMethod.valueOf(method), path)
            .with(user(author.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"title\":\"글 %s\",\"description\":\"설명\",\"neighborhoodId\":%s,%s}"
                    .formatted(UUID.randomUUID(), neighborhood, fields)));
  }

  private static String id(ResultActions created) throws Exception {
    return JsonPath.read(created.andReturn().getResponse().getContentAsString(), "$.id");
  }

  @Test
  void lostAnimalsAreFoundByKindAndWord() throws Exception {
    String insert =
        "lost_found_alert (id, reporter_member_id, kind, animal_kind, title, description,"
            + " last_seen_at, approx_location)"
            + " VALUES (?, ?, 'LOST', 'PARROT', ?, '초록색 앵무새', now(), 'POINT(127 37)')";
    String bird = insert(insert, AUTHOR);

    assertThat(ids("/api/v1/lost-found/alerts?animalKind=PARROT", null)).containsExactly(bird);
    assertThat(ids("/api/v1/lost-found/alerts?animalKind=BIRD", null)).containsExactly(bird);
    assertThat(ids("/api/v1/lost-found/alerts?animalKind=REPTILE", null)).isEmpty();
    assertThat(ids("/api/v1/lost-found/alerts?q=앵무새", null)).containsExactly(bird);
    assertThat(ids("/api/v1/lost-found/alerts?animalKind=CAT&q=앵무새", null)).isEmpty();
  }

  @Test
  void anEventThatHasBegunLeavesTheFeedButKeepsItsPage() throws Exception {
    String insert =
        "gathering (id, host_member_id, title, description, location, starts_at, capacity, status,"
            + " created_at) VALUES (?, ?, ?, 'd', 'l', now() + interval '%s', 5, 'ACTIVE', now())";
    String past = insert(insert.formatted("-1 hour"), AUTHOR);
    String soon = insert(insert.formatted("1 hour"), AUTHOR);

    String feed =
        mockMvc
            .perform(get("/api/v1/discovery").param("limit", "50"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(feed).contains(soon).doesNotContain(past);
    mockMvc.perform(get("/api/v1/gatherings/" + past)).andExpect(status().isOk());
  }

  /** Posts that choose a neighborhood and posts that only write their address are in the same list. */
  @Test
  void aTownShowsEveryKindOfPostAboutItNewestFirst() throws Exception {
    UUID town = jdbc.queryForObject("SELECT id FROM neighborhood WHERE name = '경남 고성군'", UUID.class);
    UUID other = jdbc.queryForObject("SELECT id FROM neighborhood WHERE name LIKE '강원% 고성군'", UUID.class);
    List<String> here = new ArrayList<>();
    for (UUID place : List.of(town, other)) {
      for (String into :
          List.of(
              "market_listing (id, owner_member_id, kind, title, description, created_at, neighborhood_id) VALUES (?, ?, 'SHARE', ?, 'd', '2026-02-01Z', '%s')",
              "adoption_listing (id, publisher_member_id, title, description, species, created_at, neighborhood_id) VALUES (?, ?, ?, 'd', 'DOG', '2026-02-02Z', '%s')",
              "lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at, created_at, neighborhood_id) VALUES (?, ?, 'LOST', ?, 'd', '2026-01-01Z', '2026-02-03Z', '%s')",
              "gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at, neighborhood_id) VALUES (?, ?, ?, 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', '2026-02-04Z', '%s')",
              "care_request (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at, neighborhood_id) VALUES (?, ?, ?, 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', '2026-02-05Z', now(), '%s')")) {
        String id = insert(into.formatted(place), AUTHOR);
        if (place.equals(town)) here.addFirst(id);
      }
    }
    String review =
        "hospital_review (id, author_member_id, hospital_name, address, rating, body, created_at) VALUES (?, ?, ?, '%s', 5, 'b', '2026-02-06Z')";
    here.addFirst(insert(review.formatted("경상남도 고성군 고성읍 1"), AUTHOR));
    insert(review.formatted("강원특별자치도 고성군 간성읍 1"), AUTHOR);
    String volunteer =
        "volunteer_opportunity (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status, created_at) VALUES (?, ?, ?, 'd', 'o', '%s', '2100-01-01Z', 5, 'OPEN', '2026-02-07Z')";
    here.addFirst(insert(volunteer.formatted("경남 고성군"), AUTHOR));
    insert(volunteer.formatted("경남 고성군청소년센터"), AUTHOR);

    String path = "/api/v1/discovery/neighborhoods/" + town;
    String first = mockMvc.perform(get(path).param("limit", "4")).andReturn().getResponse().getContentAsString();
    String cursor = JsonPath.read(first, "$.page.nextCursor");
    String rest = mockMvc.perform(get(path).param("cursor", cursor)).andReturn().getResponse().getContentAsString();
    List<String> found = new ArrayList<>(JsonPath.<List<String>>read(first, "$.items[*].id"));
    found.addAll(JsonPath.<List<String>>read(rest, "$.items[*].id"));
    assertThat(found).containsExactlyElementsOf(here);
    mockMvc
        .perform(get("/api/v1/discovery/neighborhoods/" + UUID.randomUUID()))
        .andExpect(status().isNotFound());
  }

  private String insert(String into, UUID author) {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO " + into, id, author, "글 " + id);
    return id.toString();
  }

  /** Follows the list two posts at a time until it ends. */
  private List<String> ids(String path, UUID reader) throws Exception {
    List<String> ids = new ArrayList<>();
    String cursor = null;
    do {
      var request = get(path).param("limit", "2");
      if (reader != null) request.with(user(reader.toString()).roles("MEMBER"));
      if (cursor != null) request.param("cursor", cursor);
      String body =
          mockMvc
              .perform(request)
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();
      ids.addAll(JsonPath.<List<String>>read(body, "$.items[*].id"));
      cursor = JsonPath.read(body, "$.nextCursor");
    } while (Objects.nonNull(cursor) && ids.size() < 200);
    return ids;
  }
}
