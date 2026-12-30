package com.townpet.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.common.DomainProblemException;
import com.townpet.member.api.PostingGuard;
import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@PostgresSpringTest
class PostingGuardTest {
  private static final String TWO_LINKS = "https://a.example www.b.example";

  @Autowired PostingGuard guard;
  @Autowired PostingRules rules;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mockMvc;

  @Test
  void aBannedWordIsFoundThroughSpacesAndSymbols() {
    UUID member = member(30);
    rules.addWord(PostingRules.normalize("Bad Casino"));
    try {
      assertRefused("BANNED_WORD", () -> guard.edit(member, "제목", "best b.a-d c a s i n o here"));
      assertThatCode(() -> guard.edit(member, "제목", "a normal text")).doesNotThrowAnyException();
    } finally {
      rules.removeWord("badcasino");
    }
  }

  @Test
  void onlyNewMembersAndGuestsAreLimitedToOneLink() {
    UUID newcomer = member(1);
    UUID established = member(30);
    assertRefused("TOO_MANY_LINKS", () -> guard.edit(newcomer, TWO_LINKS));
    assertRefused("TOO_MANY_LINKS", () -> guard.guestPost("제목", TWO_LINKS));
    assertThatCode(() -> guard.edit(newcomer, "https://a.example")).doesNotThrowAnyException();
    assertThatCode(() -> guard.edit(established, TWO_LINKS)).doesNotThrowAnyException();
  }

  @Test
  void theEleventhPostWithinAnHourIsRefused() {
    UUID member = member(30);
    for (int index = 0; index < 10; index++) guard.post(member, "글 " + index);
    assertThatThrownBy(() -> guard.post(member, "글")).isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void guestsCannotWriteWhileAModeratorHasSwitchedThemOff() {
    rules.setGuests(false, false);
    try {
      assertRefused("GUEST_WRITING_OFF", () -> guard.guestPost("글"));
      assertRefused("GUEST_WRITING_OFF", () -> guard.guestComment("글"));
    } finally {
      rules.setGuests(true, true);
    }
    assertThatCode(() -> guard.guestPost("글")).doesNotThrowAnyException();
    assertThatCode(() -> guard.guestComment("글")).doesNotThrowAnyException();
  }

  @Test
  void aGuestReportsAPostOnce() throws Exception {
    UUID target = UUID.randomUUID();
    String report =
        "{\"targetType\":\"PUBLICATION\",\"targetId\":\"" + target + "\",\"reason\":\"SPAM\"}";
    mockMvc
        .perform(
            post("/api/v1/trust-reports")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(report))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/v1/trust-reports")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(report))
        .andExpect(status().isConflict());
  }

  private static void assertRefused(String code, ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            DomainProblemException.class, refused -> assertThat(refused.code()).isEqualTo(code));
  }

  private UUID member(int daysAgo) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO member_account (id, email, nickname, created_at)"
            + " VALUES (?, ?, ?, now() - make_interval(days => ?))",
        id,
        id + "@example.com",
        "guard-" + id.toString().substring(0, 8),
        daysAgo);
    return id;
  }
}
