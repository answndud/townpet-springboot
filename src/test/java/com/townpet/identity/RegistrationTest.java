package com.townpet.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.support.PostgresSpringTest;
import com.townpet.support.SentNotifications;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@PostgresSpringTest
class RegistrationTest {
  private static final String PASSWORD = "Harbor-lamp-27";
  private static final String OTHER_PASSWORD = "Meadow-kite-84";

  private static final String CONFIRMATIONS =
      "/api/v1/auth/email-verifications/confirmations";

  @Autowired MockMvc mockMvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired LocalAccountTokenCapture accountTokens;
  private static int addresses;
  private int privacyVersion = 1;
  private String address = "";

  /** Sign-ups are counted per address. */
  @BeforeEach
  void comeFromAnotherAddress() {
    address = "198.51.100." + ++addresses;
  }

  @AfterEach
  void showTheFirstPrivacyPolicyAgain() {
    jdbc.update(
        "UPDATE policy_document d SET version = 1, body = v.body FROM policy_version v"
            + " WHERE d.policy_key = 'PRIVACY' AND v.policy_key = 'PRIVACY' AND v.version = 1");
  }

  @Test
  void oneAddressMakesFiveAccountsAnHourAndRefusedOnesDoNotCount() throws Exception {
    register("limit1@example.com", PASSWORD, "가입한도1").andExpect(status().isAccepted());
    for (int attempt = 0; attempt < 5; attempt++) {
      register("limit" + (10 + attempt) + "@example.com", PASSWORD, "가입한도1")
          .andExpect(status().isConflict());
    }
    for (int number = 2; number <= 5; number++) {
      register("limit" + number + "@example.com", PASSWORD, "가입한도" + number)
          .andExpect(status().isAccepted());
    }
    register("limit6@example.com", PASSWORD, "가입한도6")
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("SIGN_UP_LIMIT"));

    comeFromAnotherAddress();
    register("limit6@example.com", PASSWORD, "가입한도6").andExpect(status().isAccepted());
  }

  @Test
  void signUpsLeaveMailsForPasswordResets() throws Exception {
    register("mail@example.com", PASSWORD, "메일한도").andExpect(status().isAccepted());
    jdbc.update(
        "INSERT INTO mail_delivery (id, delivered, created_at)"
            + " SELECT gen_random_uuid(), true, now() FROM generate_series(1, 80)");
    try {
      register("late@example.com", PASSWORD, "늦은가입")
          .andExpect(status().isTooManyRequests())
          .andExpect(jsonPath("$.code").value("SIGN_UP_MAIL_LIMIT"));
      // The same answer with and without an account.
      for (String email : new String[] {"mail@example.com", "nobody@example.com"}) {
        send("/api/v1/auth/email-verifications", "{\"email\":\"" + email + "\"}")
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("SIGN_UP_MAIL_LIMIT"));
      }
      send("/api/v1/auth/password-resets", "{\"email\":\"mail@example.com\"}")
          .andExpect(status().isAccepted());
      assertThat(accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "mail@example.com"))
          .isPresent();
    } finally {
      jdbc.update("DELETE FROM mail_delivery WHERE delivered");
    }
  }

  @Test
  void aNewMemberSignsInOnlyAfterVerifyingTheEmail() throws Exception {
    register("new@example.com", PASSWORD, "초코네").andExpect(status().isAccepted());
    login("new@example.com", PASSWORD)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
    // Nobody else learns that the address has signed up.
    login("new@example.com", OTHER_PASSWORD)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("EMAIL_NOT_VERIFIED")));

    confirm(token("new@example.com")).andExpect(status().isOk());

    login("new@example.com", PASSWORD)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("MEMBER"));
  }

  @Test
  void aRegisteredEmailGetsTheSameAnswerAndKeepsItsPassword() throws Exception {
    register("owner@example.com", PASSWORD, "보리네").andExpect(status().isAccepted());
    confirm(token("owner@example.com")).andExpect(status().isOk());
    accountTokens.clear();

    register("OWNER@example.com", OTHER_PASSWORD, "다른이름").andExpect(status().isAccepted());
    assertThat(accountTokens.find(AccountTokenPurpose.ALREADY_REGISTERED, "owner@example.com"))
        .isPresent();
    accountTokens.clear();
    // One such mail a day, however often someone tries the address.
    register("owner@example.com", OTHER_PASSWORD, "또다른이름").andExpect(status().isAccepted());
    assertThat(accountTokens.find(AccountTokenPurpose.ALREADY_REGISTERED, "owner@example.com"))
        .isEmpty();

    // Not even the owner's own nickname is accepted, which would tell whose address this is.
    register("owner@example.com", OTHER_PASSWORD, "보리네")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));

    assertThat(accountTokens.find(AccountTokenPurpose.EMAIL_VERIFICATION, "owner@example.com"))
        .isEmpty();
    login("owner@example.com", OTHER_PASSWORD).andExpect(status().isUnauthorized());
    login("owner@example.com", PASSWORD).andExpect(status().isCreated());
    assertThat(nickname("owner@example.com")).isEqualTo("보리네");
  }

  @Test
  void aLinkOpensTheAccountOnlyWithThePasswordOfTheSignUp() throws Exception {
    register("victim@example.com", OTHER_PASSWORD, "남의메일").andExpect(status().isAccepted());
    String link = token("victim@example.com");

    confirm(link, PASSWORD)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("PASSWORD_MISMATCH"));
    login("victim@example.com", OTHER_PASSWORD).andExpect(status().isUnauthorized());

    confirm(link, OTHER_PASSWORD).andExpect(status().isOk());
    login("victim@example.com", OTHER_PASSWORD).andExpect(status().isCreated());
  }

  @Test
  void theBrowserOfTheLastSignUpNeedsOnlyTheLink() throws Exception {
    Cookie stranger = browser(register("browser@example.com", OTHER_PASSWORD, "브라우저"));
    Cookie owner = browser(register("browser@example.com", PASSWORD, "브라우저"));
    String link = token("browser@example.com");

    confirmIn(stranger, link)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("PASSWORD_REQUIRED"));
    send(CONFIRMATIONS, "{\"token\":\"%s\"}".formatted(link))
        .andExpect(jsonPath("$.code").value("PASSWORD_REQUIRED"));

    MvcResult opened =
        confirmIn(owner, link)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.signedIn").value(true))
            .andReturn();
    mockMvc
        .perform(get("/api/v1/members/me").cookie(opened.getResponse().getCookie("SESSION")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nickname").value("브라우저"));
    confirmIn(owner, link).andExpect(status().isBadRequest());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identity_credential"
                    + " WHERE email = 'browser@example.com' AND sign_up_browser_hash IS NULL",
                Integer.class))
        .isOne();
  }

  @Test
  void aPasswordResetAlsoVerifiesTheEmail() throws Exception {
    register("forgot@example.com", OTHER_PASSWORD, "잊은가입").andExpect(status().isAccepted());
    send("/api/v1/auth/password-resets", "{\"email\":\"forgot@example.com\"}")
        .andExpect(status().isAccepted());
    String link =
        accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "forgot@example.com").orElseThrow();

    send(
            "/api/v1/auth/password-resets/confirmations",
            "{\"token\":\"%s\",\"newPassword\":\"%s\"}".formatted(link, PASSWORD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.signedIn").value(true));

    login("forgot@example.com", PASSWORD).andExpect(status().isCreated());
    confirm(token("forgot@example.com"), PASSWORD).andExpect(status().isBadRequest());
  }

  @Test
  void aSuspendedSignUpIsVerifiedButNotSignedIn() throws Exception {
    Cookie browser = browser(register("held@example.com", PASSWORD, "정지된가입"));
    jdbc.update("UPDATE identity_credential SET enabled = false WHERE email = 'held@example.com'");

    MvcResult result =
        confirmIn(browser, token("held@example.com"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.signedIn").value(false))
            .andReturn();
    assertThat(result.getResponse().getCookie("SESSION")).isNull();
  }

  @Test
  void oneCallerAsksForTwentyAccountMailsADay() throws Exception {
    for (int number = 0; number < 20; number++) {
      send(
              number % 2 == 0 ? "/api/v1/auth/password-resets" : "/api/v1/auth/email-verifications",
              "{\"email\":\"nobody%d@example.com\"}".formatted(number))
          .andExpect(status().isAccepted());
    }
    String another = "{\"email\":\"nobody20@example.com\"}";
    send("/api/v1/auth/password-resets", another)
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("ACCOUNT_MAIL_DAILY_LIMIT"));

    comeFromAnotherAddress();
    send("/api/v1/auth/password-resets", another).andExpect(status().isAccepted());
  }

  @Test
  void signingUpAgainBeforeVerifyingReplacesTheFirstAttempt() throws Exception {
    register("twice@example.com", PASSWORD, "먼저온사람").andExpect(status().isAccepted());
    String firstToken = token("twice@example.com");
    register("twice@example.com", OTHER_PASSWORD, "두부네").andExpect(status().isAccepted());

    confirm(firstToken).andExpect(status().isBadRequest());
    confirm(token("twice@example.com"), OTHER_PASSWORD).andExpect(status().isOk());

    login("twice@example.com", PASSWORD).andExpect(status().isUnauthorized());
    login("twice@example.com", OTHER_PASSWORD).andExpect(status().isCreated());
    assertThat(nickname("twice@example.com")).isEqualTo("두부네");
  }

  @Test
  void refusesTakenOrReservedNicknamesWeakPasswordsAndMissingConsent() throws Exception {
    register("first@example.com", PASSWORD, "Mango").andExpect(status().isAccepted());

    register("second@example.com", PASSWORD, "mango")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
    register("second@example.com", PASSWORD, "운영자입니다")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("NICKNAME_NOT_ALLOWED"));
    register("second@example.com", "alllowercase1", "콩이네").andExpect(status().isBadRequest());
    register("second@example.com", PASSWORD, "콩이네", false).andExpect(status().isBadRequest());

    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM member_account WHERE email = 'second@example.com'",
                Integer.class))
        .isZero();
  }

  @Test
  void anUnverifiedSignUpKeepsItsNicknameForSevenDays() throws Exception {
    register("slow@example.com", PASSWORD, "느린가입").andExpect(status().isAccepted());
    signedUpDaysAgo("slow@example.com", 6);
    register("quick@example.com", PASSWORD, "느린가입")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));

    // Signing up again starts the seven days over.
    signedUpDaysAgo("slow@example.com", 8);
    register("slow@example.com", PASSWORD, "느린가입").andExpect(status().isAccepted());
    register("quick@example.com", PASSWORD, "느린가입").andExpect(status().isConflict());

    signedUpDaysAgo("slow@example.com", 8);
    register("quick@example.com", PASSWORD, "느린가입").andExpect(status().isAccepted());

    assertThat(nickname("quick@example.com")).isEqualTo("느린가입");
    assertThat(nickname("slow@example.com")).startsWith("회원_");
    confirm(token("slow@example.com")).andExpect(status().isOk());
    login("slow@example.com", PASSWORD).andExpect(status().isCreated());
    assertThat(SentNotifications.titles(jdbc, "slow@example.com", "/profile"))
        .containsExactly("닉네임을 새로 정해 주세요");
  }

  @Test
  void aVerifiedMemberKeepsTheNicknameHoweverOldTheAccountIs() throws Exception {
    register("old@example.com", PASSWORD, "오래된회원").andExpect(status().isAccepted());
    confirm(token("old@example.com")).andExpect(status().isOk());
    signedUpDaysAgo("old@example.com", 400);

    register("wants@example.com", PASSWORD, "오래된회원")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
    assertThat(nickname("old@example.com")).isEqualTo("오래된회원");
  }

  @Test
  void aSecondAttemptDoesNotTellWhetherTheAddressHasAnAccount() throws Exception {
    register("member@example.com", PASSWORD, "진짜회원").andExpect(status().isAccepted());
    confirm(token("member@example.com")).andExpect(status().isOk());

    int number = 0;
    for (String email : new String[] {"member@example.com", "stranger@example.com"}) {
      comeFromAnotherAddress();
      String first = "떠보기" + ++number;
      register(email, OTHER_PASSWORD, first).andExpect(status().isAccepted());
      register("probe@example.com", OTHER_PASSWORD, first)
          .andExpect(status().isConflict())
          .andExpect(jsonPath("$.code").value("NICKNAME_TAKEN"));
      register(email, OTHER_PASSWORD, first).andExpect(status().isAccepted());
      // Another nickname for the same address gives the first one back.
      register(email, OTHER_PASSWORD, first + "b").andExpect(status().isAccepted());
      register("probe" + number + "@example.com", OTHER_PASSWORD, first)
          .andExpect(status().isAccepted());
    }
    assertThat(nickname("member@example.com")).isEqualTo("진짜회원");

    jdbc.update("UPDATE nickname_reservation SET reserved_at = now() - interval '8 days'");
    comeFromAnotherAddress();
    register("later@example.com", PASSWORD, "떠보기1b").andExpect(status().isAccepted());
  }

  private void signedUpDaysAgo(String email, int days) {
    jdbc.update(
        "UPDATE member_account SET created_at = now() - make_interval(days => ?) WHERE email = ?",
        days,
        email);
  }

  @Test
  void aSignUpKeepsWhichTextsWereAgreedToAndTheLatestAttemptCounts() throws Exception {
    privacyVersion = 2;
    register("consent@example.com", PASSWORD, "동의한이")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("POLICY_CHANGED"));
    assertThat(consents("consent@example.com")).isEmpty();

    privacyVersion = 1;
    register("consent@example.com", PASSWORD, "동의한이").andExpect(status().isAccepted());
    assertThat(consents("consent@example.com")).containsExactly("PRIVACY 1", "TERMS 1");

    publishNewPrivacyPolicy();
    register("consent@example.com", PASSWORD, "동의한이").andExpect(status().isConflict());
    privacyVersion = 2;
    register("consent@example.com", PASSWORD, "동의한이").andExpect(status().isAccepted());
    assertThat(consents("consent@example.com")).containsExactly("PRIVACY 2", "TERMS 1");
    confirm(token("consent@example.com")).andExpect(status().isOk());

    // Someone else signing up with the address does not change what its owner agreed to.
    jdbc.update("UPDATE member_policy_consent SET agreed_at = '2026-01-01T00:00:00Z'");
    register("consent@example.com", OTHER_PASSWORD, "다른이").andExpect(status().isAccepted());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM member_policy_consent WHERE agreed_at = '2026-01-01T00:00:00Z'",
                Integer.class))
        .isEqualTo(jdbc.queryForObject("SELECT count(*) FROM member_policy_consent", Integer.class));
  }

  private void publishNewPrivacyPolicy() {
    jdbc.update(
        "INSERT INTO policy_version (policy_key, version, title, body)"
            + " SELECT policy_key, 2, title, 'new' FROM policy_document WHERE policy_key = 'PRIVACY'");
    jdbc.update(
        "UPDATE policy_document SET version = 2, body = 'new' WHERE policy_key = 'PRIVACY'");
  }

  private List<String> consents(String email) {
    return jdbc.queryForList(
        "SELECT c.policy_key || ' ' || c.version FROM member_policy_consent c"
            + " JOIN member_account m ON m.id = c.member_id WHERE m.email = ? ORDER BY 1",
        String.class,
        email);
  }

  private ResultActions register(String email, String password, String nickname) throws Exception {
    return register(email, password, nickname, true);
  }

  private ResultActions register(String email, String password, String nickname, boolean agreed)
      throws Exception {
    return send(
        "/api/v1/auth/registrations",
        "{\"email\":\"%s\",\"password\":\"%s\",\"nickname\":\"%s\",\"agreed\":%s,"
            .formatted(email, password, nickname, agreed)
            + "\"termsVersion\":1,\"privacyVersion\":%d}"
            .formatted(privacyVersion));
  }

  private ResultActions login(String email, String password) throws Exception {
    return send(
        "/api/v1/auth/sessions",
        "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
  }

  private ResultActions confirm(String token) throws Exception {
    return confirm(token, PASSWORD);
  }

  private ResultActions confirm(String token, String password) throws Exception {
    return send(
        CONFIRMATIONS,
        "{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password));
  }

  private static Cookie browser(ResultActions signUp) throws Exception {
    Cookie cookie =
        signUp.andExpect(status().isAccepted()).andReturn().getResponse().getCookie("TOWNPET_SIGN_UP");
    assertThat(cookie).isNotNull();
    return cookie;
  }

  private ResultActions confirmIn(Cookie browser, String token) throws Exception {
    return send(CONFIRMATIONS, "{\"token\":\"%s\"}".formatted(token), browser);
  }

  private ResultActions send(String path, String body, Cookie... cookies) throws Exception {
    var call = post(path);
    if (cookies.length > 0) call.cookie(cookies);
    return mockMvc.perform(
        call
            .with(csrf())
            .with(
                request -> {
                  request.setRemoteAddr(address);
                  return request;
                })
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private String token(String email) {
    return accountTokens.find(AccountTokenPurpose.EMAIL_VERIFICATION, email).orElseThrow();
  }

  private String nickname(String email) {
    return jdbc.queryForObject(
        "SELECT nickname FROM member_account WHERE email = ?::citext", String.class, email);
  }
}
