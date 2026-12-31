package com.townpet.relationship;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class BlockedApplicationsTest {
  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "/api/v1/gatherings/%s/participants | {} | gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
        "/api/v1/care/requests/%s/applications | {\"message\":\"m\"} | care_request (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())",
        "/api/v1/volunteer/%s/applications | {\"message\":\"m\"} | volunteer_opportunity (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status) VALUES (?, ?, 't', 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN')",
        "/api/v1/lost-found/alerts/%s/sightings | {\"seenAt\":\"2026-01-02T00:00:00Z\",\"description\":\"d\",\"latitude\":37,\"longitude\":127} | lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at, approx_location) VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)')"
      })
  void aBlockInEitherDirectionAnswersAsIfThePostDidNotExist(String path, String body, String insert)
      throws Exception {
    UUID author = member();
    UUID post = UUID.randomUUID();
    jdbc.update("INSERT INTO " + insert, post, author);
    UUID blockedByAuthor = member();
    UUID blocksAuthor = member();
    block(author, blockedByAuthor);
    block(blocksAuthor, author);

    String address = path.formatted(post);
    send(blockedByAuthor, address, body).andExpect(status().isNotFound());
    send(blocksAuthor, address, body).andExpect(status().isNotFound());
    send(member(), address, body).andExpect(status().is2xxSuccessful());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "/api/v1/marketplace/listings/%s | market_listing (id, owner_member_id, kind, title, description, price_krw) VALUES (?, ?, 'SELL', 't', 'd', 1000)",
        "/api/v1/gatherings/%s | gathering (id, host_member_id, title, description, location, starts_at, capacity, status, created_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
        "/api/v1/care/requests/%s | care_request (id, requester_member_id, title, description, location, starts_at, ends_at, status, created_at, updated_at) VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', '2100-01-02Z', 'OPEN', now(), now())",
        "/api/v1/adoptions/%s | adoption_listing (id, publisher_member_id, title, description, species) VALUES (?, ?, 't', 'd', 'dog')",
        "/api/v1/hospital-reviews/%s | hospital_review (id, author_member_id, hospital_name, address, rating, body) VALUES (?, ?, 'h', 'a', 5, 'b')",
        "/api/v1/volunteer/%s | volunteer_opportunity (id, publisher_member_id, title, description, organization, location, starts_at, capacity, status) VALUES (?, ?, 't', 'd', 'o', 'l', '2100-01-01Z', 5, 'OPEN')",
        "/api/v1/lost-found/alerts/%s | lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at, approx_location) VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)')",
        "/api/v1/lost-found/alerts/%s/sightings | lost_found_alert (id, reporter_member_id, kind, title, description, last_seen_at, approx_location) VALUES (?, ?, 'LOST', 't', 'd', '2026-01-01Z', 'POINT(127 37)')"
      })
  void aBlockInEitherDirectionHidesThePageOfAPost(String path, String insert) throws Exception {
    UUID author = member();
    UUID post = UUID.randomUUID();
    jdbc.update("INSERT INTO " + insert, post, author);
    UUID blockedByAuthor = member();
    UUID blocksAuthor = member();
    block(author, blockedByAuthor);
    block(blocksAuthor, author);

    String address = path.formatted(post);
    read(blockedByAuthor, address).andExpect(status().isNotFound());
    read(blocksAuthor, address).andExpect(status().isNotFound());
    read(member(), address).andExpect(status().isOk());
    read(author, address).andExpect(status().isOk());
    mockMvc.perform(get(address)).andExpect(status().isOk());
  }

  @Test
  void aMemberWithAPlanStillSeesThePageAndCanLeaveIt() throws Exception {
    UUID host = member();
    UUID guest = member();
    UUID gathering = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO gathering (id, host_member_id, title, description, location, starts_at,"
            + " capacity, status, created_at)"
            + " VALUES (?, ?, 't', 'd', 'l', '2100-01-01Z', 5, 'ACTIVE', now())",
        gathering,
        host);
    String address = "/api/v1/gatherings/" + gathering;
    send(guest, address + "/participants", "{}").andExpect(status().is2xxSuccessful());
    block(host, guest);

    read(guest, address).andExpect(status().isOk());
    mockMvc
        .perform(
            delete(address + "/participants/me")
                .with(user(guest.toString()).roles("MEMBER"))
                .with(csrf()))
        .andExpect(status().is2xxSuccessful());
    read(guest, address).andExpect(status().isNotFound());
  }

  private ResultActions read(UUID member, String path) throws Exception {
    return mockMvc.perform(get(path).with(user(member.toString()).roles("MEMBER")));
  }

  private ResultActions send(UUID member, String path, String body) throws Exception {
    return mockMvc.perform(
        post(path)
            .with(user(member.toString()).roles("MEMBER"))
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void block(UUID blocker, UUID blocked) {
    jdbc.update(
        "INSERT INTO relationship_block VALUES (gen_random_uuid(), ?, ?, now())", blocker, blocked);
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
