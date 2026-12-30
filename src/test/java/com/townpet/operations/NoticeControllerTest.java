package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@PostgresSpringTest
class NoticeControllerTest {
  @Autowired NoticeController notices;
  @Autowired JdbcTemplate jdbc;

  @Test
  void readersSeePublishedNoticesAndPinnedOnesOnTop() {
    UUID moderator =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE role = 'MODERATOR' LIMIT 1",
            UUID.class);
    notices.create(moderator, request("이용 안내", false, true));
    notices.create(moderator, request("점검 안내", true, true));
    UUID pinned = notices.published(true).getFirst().id();

    assertThat(notices.published(true)).extracting(n -> n.title()).containsExactly("점검 안내");
    assertThat(notices.published(false)).hasSize(2);

    notices.update(moderator, pinned, request("점검 끝", true, false));

    assertThat(notices.published(true)).isEmpty();
    assertThat(notices.published(false)).extracting(n -> n.title()).containsExactly("이용 안내");
    assertThat(notices.all()).extracting(n -> n.title()).containsExactly("점검 끝", "이용 안내");
  }

  private static NoticeController.NoticeRequest request(
      String title, boolean pinned, boolean published) {
    return new NoticeController.NoticeRequest(title, "내용", pinned, published);
  }
}
