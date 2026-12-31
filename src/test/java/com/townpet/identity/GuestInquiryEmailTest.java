package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.operations.api.GuestInquiryAnswered;
import com.townpet.operations.api.GuestInquiryReplies;
import com.townpet.support.PostgresSpringTest;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

@PostgresSpringTest
class GuestInquiryEmailTest {
  private static final String ADDRESS = "guest@example.com";
  private static Cookie moderatorSession;

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired GuestInquiryReplies replies;
  @Autowired MailDeliveryLog deliveries;
  @Autowired TransactionTemplate transaction;

  private final List<MimeMessage> sent = new ArrayList<>();
  private boolean mailServerDown;

  @Test
  void theAnswerIsMailedOnceAndTheAddressIsForgotten() throws Exception {
    UUID id = ask("답장 문의", ADDRESS);

    handle(id, "고쳤습니다")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.replyStatus").value("WAITING"))
        .andExpect(
            result ->
                assertThat(result.getResponse().getContentAsString()).doesNotContain(ADDRESS));
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM event_publication WHERE serialized_event LIKE ?",
                Integer.class,
                "%" + ADDRESS + "%"))
        .isZero();

    mailServerDown = true;
    deliver(id);
    assertThat(row(id)).containsEntry("reply_status", "FAILED").containsEntry("reply_email", ADDRESS);

    mailServerDown = false;
    asModerator(post("/api/admin/corrections/" + id + "/mail"), "{}").andExpect(status().isOk());
    deliver(id);
    deliver(id);

    assertThat(sent).hasSize(1);
    assertThat(sent.getFirst().getAllRecipients()[0]).hasToString(ADDRESS);
    assertThat((String) sent.getFirst().getContent())
        .contains("고쳤습니다", "https://townpet.example/contact")
        .doesNotContain("답장 문의", "비회원이 쓴 내용");
    assertThat(row(id)).containsEntry("reply_status", "SENT").containsEntry("reply_email", null);
    asModerator(post("/api/admin/corrections/" + id + "/mail"), "{}")
        .andExpect(status().isConflict());
  }

  @Test
  void closingWithoutAnAnswerForgetsTheAddressAndMailsNothing() throws Exception {
    UUID id = ask("답 없는 문의", ADDRESS);

    handle(id, "").andExpect(status().isOk());
    deliver(id);

    assertThat(sent).isEmpty();
    assertThat(row(id)).containsEntry("reply_status", null).containsEntry("reply_email", null);
  }

  @Test
  void aBrokenAddressIsRefusedAndAMemberLeavesNone() throws Exception {
    send(post("/api/corrections"), "깨진 주소", "guest@").andExpect(status().isBadRequest());

    UUID member =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE role = 'MEMBER' ORDER BY email LIMIT 1",
            UUID.class);
    send(
            post("/api/corrections").with(user(member.toString()).roles("MEMBER")),
            "회원 문의",
            ADDRESS)
        .andExpect(status().isCreated());
    assertThat(row(find("회원 문의"))).containsEntry("reply_email", null);
  }

  private UUID ask(String title, String email) throws Exception {
    send(post("/api/corrections"), title, email).andExpect(status().isCreated());
    return find(title);
  }

  private UUID find(String title) {
    return jdbc.queryForObject(
        "SELECT id FROM correction_request WHERE title = ?", UUID.class, title);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, String title, String email)
      throws Exception {
    return mockMvc.perform(
        request
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"kind\":\"INQUIRY\",\"title\":\"%s\",\"body\":\"비회원이 쓴 내용\",\"replyEmail\":\"%s\"}"
                    .formatted(title, email)));
  }

  private ResultActions handle(UUID id, String answer) throws Exception {
    return asModerator(
        patch("/api/admin/corrections/" + id),
        "{\"status\":\"REVIEWED\",\"answer\":\"%s\"}".formatted(answer));
  }

  private ResultActions asModerator(MockHttpServletRequestBuilder request, String body)
      throws Exception {
    return mockMvc.perform(
        request
            .cookie(moderator())
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  /** A moderator can set up the second factor only once, so the tests share the session. */
  private Cookie moderator() throws Exception {
    if (moderatorSession == null) {
      Cookie session =
          mockMvc
              .perform(
                  post("/api/v1/auth/sessions")
                      .with(csrf())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(
                          "{\"email\":\"demo-moderator@townpet.local\",\"password\":\"townpet-demo-123!\"}"))
              .andExpect(status().isCreated())
              .andReturn()
              .getResponse()
              .getCookie("SESSION");
      moderatorSession = MfaTestSupport.completeEnrollment(mockMvc, Objects.requireNonNull(session));
    }
    return moderatorSession;
  }

  private Map<String, Object> row(UUID id) {
    return jdbc.queryForMap(
        "SELECT reply_email, reply_status FROM correction_request WHERE id = ?", id);
  }

  private void deliver(UUID id) {
    JavaMailSenderImpl mailSender =
        new JavaMailSenderImpl() {
          @Override
          protected void doSend(MimeMessage[] messages, Object[] originals) {
            if (mailServerDown) throw new MailSendException("down");
            sent.addAll(List.of(messages));
          }
        };
    GuestInquiryEmailListener listener =
        new GuestInquiryEmailListener(
            mailSender,
            new TownpetEmailProperties(
                true, "no-reply@townpet.local", URI.create("https://townpet.example"), "unused"),
            replies,
            deliveries);
    transaction.executeWithoutResult(status -> listener.send(new GuestInquiryAnswered(id)));
  }
}
