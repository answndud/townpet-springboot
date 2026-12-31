package com.townpet.operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.townpet.support.PostgresSpringTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;

@PostgresSpringTest
@WithMockUser(roles = "MODERATOR")
class PolicyDocumentControllerTest {
  @Autowired PolicyDocumentController policies;
  @Autowired JdbcTemplate jdbc;

  @ParameterizedTest
  @ValueSource(strings = {"TERMS", "PRIVACY", "RULES"})
  void theFirstDraftStaysPrivateWhileValuesAreOpen(String key) {
    assertThat(policies.draft(key).body()).contains(PolicyDocumentController.OPEN_VALUE);
    assertThatThrownBy(() -> policies.publish(key)).isInstanceOf(PolicyNotReadyException.class);
    assertThat(policies.published(key).body())
        .startsWith("TownPet")
        .doesNotContain(PolicyDocumentController.OPEN_VALUE);
  }

  @Test
  void readersSeeAnEditOnlyAfterItIsPublished() {
    UUID moderator =
        jdbc.queryForObject(
            "SELECT member_id FROM identity_credential WHERE role = 'MODERATOR' LIMIT 1",
            UUID.class);
    PolicyDocumentController.Published before = policies.published("TERMS");
    PolicyDocumentController.Draft first = policies.draft("TERMS");

    policies.save(moderator, request("새 약관"));
    assertThat(policies.published("TERMS")).isEqualTo(before);
    assertThat(policies.draft("TERMS").published()).isFalse();

    assertThat(policies.publish("TERMS").published()).isTrue();
    assertThat(policies.published("TERMS").body()).isEqualTo("새 약관");
    assertThat(policies.published("TERMS").publishedAt()).isNotNull();
    assertThat(policies.published("TERMS").version()).isEqualTo(before.version() + 1);
    policies.publish("TERMS");
    assertThat(
            jdbc.queryForList(
                "SELECT body FROM policy_version WHERE policy_key = 'TERMS' ORDER BY version",
                String.class))
        .containsExactly(before.body(), "새 약관");

    policies.save(moderator, request(before.body()));
    policies.publish("TERMS");
    policies.save(moderator, request(first.body()));
  }

  private static PolicyDocumentController.SaveRequest request(String body) {
    return new PolicyDocumentController.SaveRequest("TERMS", "이용약관", body);
  }
}
