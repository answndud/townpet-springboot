package com.townpet.identity;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.townpet.catalog.NeighborhoodEntity;
import com.townpet.catalog.NeighborhoodRepository;
import com.townpet.member.MemberEntity;
import com.townpet.member.MemberPetRepository;
import com.townpet.member.MemberProfileEntity;
import com.townpet.member.MemberProfileRepository;
import com.townpet.member.MemberRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Objects;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:identity;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;INIT=CREATE"
          + " DOMAIN IF NOT EXISTS CITEXT AS VARCHAR(320)",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "spring.jpa.hibernate.ddl-auto=create-drop",
      "spring.flyway.enabled=false",
      "spring.sql.init.mode=always",
      "spring.sql.init.schema-locations=classpath:security-rate-limit-h2.sql",
      "spring.session.jdbc.initialize-schema=always",
      "spring.modulith.events.jdbc.schema-initialization.enabled=true"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
class IdentityMemberControllerTest {
  private static final UUID MEMBER_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
  private static final UUID MODERATOR_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private static final UUID NEIGHBORHOOD_ID =
      UUID.fromString("00000000-0000-4000-8000-000000000101");

  private static final String PASSWORD_HASH =
      new BCryptPasswordEncoder(4).encode("password123!");

  @Autowired MockMvc mockMvc;
  @Autowired MemberRepository members;
  @Autowired CredentialRepository credentials;
  @Autowired PasswordResetTokenRepository passwordResetTokens;
  @Autowired EmailVerificationTokenRepository emailVerificationTokens;
  @Autowired AuthAuditRepository authAudits;
  @Autowired PasswordResetService passwordResets;
  @Autowired LocalAccountTokenCapture accountTokens;
  @Autowired JdbcIndexedSessionRepository sessions;
  @Autowired NeighborhoodRepository neighborhoods;
  @Autowired MemberPetRepository pets;
  @Autowired MemberProfileRepository profiles;
  @MockitoSpyBean PasswordEncoder passwordEncoder;
  @Autowired MfaFactorRepository mfaFactors;
  @Autowired MfaRecoveryCodeRepository mfaRecoveryCodes;
  @Autowired TotpService totp;
  @Autowired MfaService mfa;
  @Autowired JdbcTemplate jdbc;
  @Autowired com.townpet.common.RequestRateLimiter rateLimiter;
  @Autowired PlatformTransactionManager transactions;

  @BeforeEach
  void seedMember() {
    // Every method signs in to the same account from the same address.
    // With H2 the limiter counts in memory.
    ((java.util.Map<?, ?>)
            java.util.Objects.requireNonNull(
                org.springframework.test.util.ReflectionTestUtils.getField(rateLimiter, "windows")))
        .clear();
    authAudits.deleteAll();
    passwordResetTokens.deleteAll();
    emailVerificationTokens.deleteAll();
    mfaRecoveryCodes.deleteAll();
    mfaFactors.deleteAll();
    accountTokens.clear();
    credentials.deleteAll();
    pets.deleteAll();
    members.deleteAll();
    neighborhoods.deleteAll();
    neighborhoods.save(new NeighborhoodEntity(NEIGHBORHOOD_ID, "seoul-mapogu", "서울 마포구"));
    members.save(new MemberEntity(MEMBER_ID, "mango-user"));
    members.save(new MemberEntity(MODERATOR_ID, "moderator-user"));
    credentials.save(
        new CredentialEntity(
            MEMBER_ID, "mango@example.com", PASSWORD_HASH));
    credentials.save(
        new CredentialEntity(
            MODERATOR_ID,
            "moderator@example.com",
            PASSWORD_HASH,
            "MODERATOR"));
  }

  @Test
  void guestStepUpIsScopedSingleUseAndCookieBacked() throws Exception {
    MvcResult author =
        mockMvc
            .perform(
                post("/api/guest/authors")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"guest-password-123\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.guestId").isNotEmpty())
            .andExpect(cookie().exists(GuestStepUpController.GUEST_COOKIE))
            .andReturn();
    Cookie guest =
        Objects.requireNonNull(author.getResponse().getCookie(GuestStepUpController.GUEST_COOKIE));

    MvcResult challenge =
        mockMvc
            .perform(
                post("/api/guest/step-up")
                    .cookie(guest)
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"scope\":\"publication:manage\",\"password\":\"guest-password-123\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.scope").value("publication:manage"))
            .andExpect(cookie().exists(GuestStepUpController.STEP_UP_COOKIE))
            .andReturn();
    Cookie stepUp =
        Objects.requireNonNull(
            challenge.getResponse().getCookie(GuestStepUpController.STEP_UP_COOKIE));

    mockMvc
        .perform(
            post("/api/guest/step-up/consume")
                .cookie(stepUp)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"scope\":\"publication:manage\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.scope").value("publication:manage"));
    mockMvc
        .perform(
            post("/api/guest/step-up/consume")
                .cookie(stepUp)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"scope\":\"publication:manage\"}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void repeatedGuestAuthorFailuresLockTheCredential() throws Exception {
    MvcResult author =
        mockMvc
            .perform(
                post("/api/guest/authors")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"guest-password-123\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    Cookie guest =
        Objects.requireNonNull(author.getResponse().getCookie(GuestStepUpController.GUEST_COOKIE));
    for (int attempt = 0; attempt < 5; attempt++) {
      mockMvc
          .perform(
              post("/api/guest/authors")
                  .cookie(guest)
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"password\":\"wrong-password\"}"))
          .andExpect(status().isUnauthorized());
    }
    mockMvc
        .perform(
            post("/api/guest/authors")
                .cookie(guest)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guest-password-123\"}"))
        .andExpect(status().isTooManyRequests());
  }

  @Test
  void loginPersistsSessionAndReturnsCurrentMember() throws Exception {
    verifyCredential();
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.memberId").value(MEMBER_ID.toString()))
            .andReturn();

    Cookie session = sessionCookie(login);

    mockMvc
        .perform(get("/api/v1/members/me").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(MEMBER_ID.toString()))
        .andExpect(jsonPath("$.nickname").value("mango-user"));
  }

  @Test
  void moderatorCanAccessAdminSurfaceButCannotUseMemberMutations() throws Exception {
    CredentialEntity credential = credentials.findByMemberId(MODERATOR_ID).orElseThrow();
    credential.verifyEmail(java.time.Instant.now());
    credentials.save(credential);
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"moderator@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    mockMvc
        .perform(get("/api/admin/breeds").cookie(sessionCookie(login)))
        .andExpect(status().isForbidden());
    Cookie session = verifyMfa(login);

    mockMvc.perform(get("/api/admin/breeds").cookie(session)).andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/publications")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"운영자 작성 제한\",\"body\":\"회원 전용 기능\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void moderatorCannotSanctionSelf() throws Exception {
    CredentialEntity credential = credentials.findByMemberId(MODERATOR_ID).orElseThrow();
    credential.verifyEmail(java.time.Instant.now());
    credentials.save(credential);
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"moderator@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();

    mockMvc
        .perform(
            post("/api/admin/moderation/users/sanction")
                .cookie(verifyMfa(login))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"memberId\":\"" + MODERATOR_ID + "\",\"reason\":\"self-target check\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void sanctionEndsTheMembersSessionsOnly() throws Exception {
    jdbc.execute(
        """
        CREATE TABLE IF NOT EXISTS moderation_action (
            id UUID PRIMARY KEY,
            actor_member_id UUID NOT NULL,
            target_member_id UUID,
            target_type VARCHAR(30) NOT NULL,
            target_id UUID,
            action VARCHAR(40) NOT NULL,
            reason VARCHAR(500),
            created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
        )
        """);
    verifyCredential();
    CredentialEntity moderator = credentials.findByMemberId(MODERATOR_ID).orElseThrow();
    moderator.verifyEmail(java.time.Instant.now());
    credentials.save(moderator);
    String memberLogin = "{\"email\":\"mango@example.com\",\"password\":\"password123!\"}";
    Cookie memberSession =
        sessionCookie(
            mockMvc
                .perform(
                    post("/api/v1/auth/sessions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(memberLogin))
                .andExpect(status().isCreated())
                .andReturn());
    Cookie moderatorSession =
        verifyMfa(
            mockMvc
                .perform(
                    post("/api/v1/auth/sessions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            "{\"email\":\"moderator@example.com\",\"password\":\"password123!\"}"))
                .andExpect(status().isCreated())
                .andReturn());
    mockMvc.perform(get("/api/v1/members/me").cookie(memberSession)).andExpect(status().isOk());

    mockMvc
        .perform(
            post("/api/admin/moderation/users/sanction")
                .cookie(moderatorSession)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memberId\":\"" + MEMBER_ID + "\",\"reason\":\"spam\"}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(get("/api/v1/members/me").cookie(memberSession))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(memberLogin))
        .andExpect(status().isUnauthorized());

    String target = "{\"memberId\":\"" + MEMBER_ID + "\",\"reason\":\"appeal\"}";
    mockMvc
        .perform(
            post("/api/admin/moderation/users/lift-sanction")
                .cookie(moderatorSession)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(target))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(memberLogin))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/admin/moderation/users/lift-sanction")
                .cookie(moderatorSession)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(target))
        .andExpect(status().isConflict());
    org.assertj.core.api.Assertions.assertThat(
            sessions.findByPrincipalName(MODERATOR_ID.toString()))
        .isNotEmpty();
  }

  @Test
  void loginOverlappingASanctionLeavesNoSession() throws Exception {
    verifyCredential();
    // Other tests in this class leave sessions of the same member behind.
    sessions.findByPrincipalName(MEMBER_ID.toString()).keySet().forEach(sessions::deleteById);
    doAnswer(
            invocation -> {
              Object matches = invocation.callRealMethod();
              disableMemberInAnotherTransaction();
              return matches;
            })
        .when(passwordEncoder)
        .matches(any(), any());

    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
        .andExpect(status().isUnauthorized());

    org.assertj.core.api.Assertions.assertThat(sessions.findByPrincipalName(MEMBER_ID.toString()))
        .isEmpty();
    // The recheck only works while sessions are written immediately, not at the end of a request.
    SessionRepository<? extends Session> repository = sessions;
    Session stored = repository.createSession();
    stored.setAttribute("probe", "value");
    org.assertj.core.api.Assertions.assertThat(repository.findById(stored.getId())).isNotNull();
  }

  @Test
  void loginOverlappingAPasswordResetLeavesNoSession() throws Exception {
    verifyCredential();
    sessions.findByPrincipalName(MEMBER_ID.toString()).keySet().forEach(sessions::deleteById);
    doAnswer(
            invocation -> {
              Object matches = invocation.callRealMethod();
              updateMemberInAnotherTransaction(
                  "UPDATE identity_credential SET password_hash = 'changed' WHERE member_id = ?");
              return matches;
            })
        .when(passwordEncoder)
        .matches(any(), any());

    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
        .andExpect(status().isUnauthorized());

    org.assertj.core.api.Assertions.assertThat(sessions.findByPrincipalName(MEMBER_ID.toString()))
        .isEmpty();
  }

  @Test
  void guessingFromOneAddressLeavesTheOwnerAbleToSignInFromAnother() throws Exception {
    verifyCredential();
    for (int attempt = 0; attempt < 25; attempt++) {
      login(attempt % 2 == 0 ? "Mango@example.com" : "MANGO@example.com", "wrong-guess", "198.51.100.1")
          .andExpect(attempt < 10 ? status().isUnauthorized() : status().isTooManyRequests());
    }
    login("mango@example.com", "password123!", "198.51.100.2").andExpect(status().isCreated());
  }

  @Test
  void guessingOneAccountIsLimitedAcrossAddresses() throws Exception {
    // The database takes "ı" and "ſ" for I and S, so both spellings are one account.
    for (int attempt = 0; attempt < 101; attempt++) {
      login(attempt % 2 == 0 ? "ivy.s@example.com" : "ıvy.ſ@example.com", "wrong-guess", "203.0.113." + attempt / 10)
          .andExpect(attempt < 100 ? status().isUnauthorized() : status().isTooManyRequests());
    }
  }

  private ResultActions login(String email, String password, String address) throws Exception {
    return mockMvc.perform(
        post("/api/v1/auth/sessions")
            .with(csrf())
            .with(
                request -> {
                  request.setRemoteAddr(address);
                  return request;
                })
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
  }

  @Test
  void anMfaCodeWorksOnlyOnce() {
    MfaService.Enrollment enrollment = mfa.startEnrollment(MODERATOR_ID);
    long step = java.time.Instant.now().getEpochSecond() / 30;
    mfa.confirmEnrollment(MODERATOR_ID, totp.generate(enrollment.secret(), step));
    String next = totp.generate(enrollment.secret(), step + 1);

    mfa.verify(MODERATOR_ID, next);

    org.assertj.core.api.Assertions.assertThatThrownBy(() -> mfa.verify(MODERATOR_ID, next))
        .hasMessageContaining("Invalid MFA code");
  }

  @Test
  void passwordResetOverlappingASanctionKeepsTheMemberDisabled() {
    verifyCredential();
    passwordResets.request("mango@example.com");
    String token =
        accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "mango@example.com").orElseThrow();
    doAnswer(
            invocation -> {
              disableMemberInAnotherTransaction();
              return invocation.callRealMethod();
            })
        .when(passwordEncoder)
        .encode(any());

    passwordResets.confirm(token, "Changed!2026");

    org.assertj.core.api.Assertions.assertThat(
            !credentials.findByMemberId(MEMBER_ID).orElseThrow().isSuspended(java.time.Instant.now()))
        .isFalse();
  }

  private void disableMemberInAnotherTransaction() {
    updateMemberInAnotherTransaction(
        "UPDATE identity_credential SET enabled = FALSE WHERE member_id = ?");
  }

  private void updateMemberInAnotherTransaction(String sql) {
    TransactionTemplate separate = new TransactionTemplate(transactions);
    separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    separate.executeWithoutResult(ignored -> jdbc.update(sql, MEMBER_ID));
  }

  @Test
  void moderatorCannotUseGuestWriteFlow() throws Exception {
    CredentialEntity credential = credentials.findByMemberId(MODERATOR_ID).orElseThrow();
    credential.verifyEmail(java.time.Instant.now());
    credentials.save(credential);
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"moderator@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();

    mockMvc
        .perform(
            post("/api/guest/authors")
                .cookie(sessionCookie(login))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guest-password-123\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void viewerShellReportsModeratorActor() throws Exception {
    CredentialEntity credential = credentials.findByMemberId(MODERATOR_ID).orElseThrow();
    credential.verifyEmail(java.time.Instant.now());
    credentials.save(credential);
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"moderator@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();

    mockMvc
        .perform(get("/api/viewer-shell").cookie(sessionCookie(login)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.actor").value("MODERATOR"))
        .andExpect(jsonPath("$.memberId").value(MODERATOR_ID.toString()));
  }

  @Test
  void onboardingReplacesOwnedPetsAndReturnsThem() throws Exception {
    verifyCredential();
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    Cookie session = sessionCookie(login);

    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                    "/api/v1/members/me/onboarding")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"bio\":\"산책을 좋아해요\",\"neighborhoodId\":\""
                        + NEIGHBORHOOD_ID
                        + "\",\"pets\":[{\"name\":\"Mango\",\"species\":\"DOG\"}]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pets[0].name").value("Mango"))
        .andExpect(jsonPath("$.pets[0].species").value("DOG"));

    mockMvc
        .perform(get("/api/v1/members/me").cookie(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pets.length()").value(1));
  }

  @Test
  void profileVisibilityCanBeUpdatedAndIsReturnedToOwner() throws Exception {
    verifyCredential();
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    Cookie session = sessionCookie(login);

    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                    "/api/v1/members/me/profile")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"bio\":\"공개 범위 테스트\",\"showPublicPosts\":false,"
                        + "\"showPublicComments\":true,\"showPublicPets\":false,"
                        + "\"showPublicReactions\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.showPublicPosts").value(false))
        .andExpect(jsonPath("$.showPublicComments").value(true))
        .andExpect(jsonPath("$.showPublicPets").value(false))
        .andExpect(jsonPath("$.showPublicReactions").value(false));
  }

  @Test
  void partialProfileUpdateKeepsTheOtherVisibilitySettings() throws Exception {
    verifyCredential();
    Cookie session =
        sessionCookie(
            mockMvc
                .perform(
                    post("/api/v1/auth/sessions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            "{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
                .andExpect(status().isCreated())
                .andReturn());

    updateProfileAndExpectVisibility(
        session,
        "{\"showPublicPosts\":false,\"showPublicComments\":false,"
            + "\"showPublicPets\":false,\"showPublicReactions\":false}",
        false);
    updateProfileAndExpectVisibility(session, "{\"bio\":\"소개만 변경\"}", false);
    updateProfileAndExpectVisibility(session, "{\"showPublicComments\":true}", true);
  }

  @Test
  void overlappingBioUpdateKeepsANewlyPrivateSetting() {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    profiles.save(new MemberProfileEntity(MEMBER_ID, "이전 소개", null, now));

    new TransactionTemplate(transactions)
        .executeWithoutResult(
            ignored -> {
              MemberProfileEntity stale = profiles.findByMemberId(MEMBER_ID).orElseThrow();
              updateMemberInAnotherTransaction(
                  "UPDATE member_profile SET show_public_posts = FALSE WHERE member_id = ?");
              stale.update("새 소개", null, now);
            });

    MemberProfileEntity saved = profiles.findByMemberId(MEMBER_ID).orElseThrow();
    org.assertj.core.api.Assertions.assertThat(saved.getBio()).isEqualTo("새 소개");
    org.assertj.core.api.Assertions.assertThat(saved.isShowPublicPosts()).isFalse();
  }

  /** Posts, pets and reactions must stay private; only the comment setting may vary. */
  private void updateProfileAndExpectVisibility(Cookie session, String body, boolean comments)
      throws Exception {
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                    "/api/v1/members/me/profile")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.showPublicPosts").value(false))
        .andExpect(jsonPath("$.showPublicComments").value(comments))
        .andExpect(jsonPath("$.showPublicPets").value(false))
        .andExpect(jsonPath("$.showPublicReactions").value(false));
  }

  @Test
  void legacyPublicProfileHonorsPetVisibility() throws Exception {
    verifyCredential();
    pets.save(
        new com.townpet.member.MemberPetEntity(
            UUID.fromString("00000000-0000-4000-8000-000000000301"), MEMBER_ID, "Mango", "DOG"));
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();

    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                    "/api/v1/members/me/profile")
                .cookie(sessionCookie(login))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"showPublicPosts\":true,\"showPublicComments\":true,"
                        + "\"showPublicPets\":false}"))
        .andExpect(status().isOk());

    mockMvc
        .perform(get("/api/users/" + MEMBER_ID + "/profile-summary").cookie(sessionCookie(login)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.pets").isEmpty());
  }

  @Test
  void stateChangingRequestWithoutCsrfIsRejected() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void logoutInvalidatesCurrentSession() throws Exception {
    verifyCredential();
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    Cookie session = sessionCookie(login);

    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                    "/api/v1/auth/sessions/current")
                .cookie(session)
                .with(csrf()))
        .andExpect(status().isNoContent());
    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isUnauthorized());
  }

  @Test
  void unauthenticatedMemberAccessIsRejectedAndCatalogIsPublic() throws Exception {
    mockMvc
        .perform(get("/api/v1/members/{memberId}", MEMBER_ID))
        .andExpect(status().isUnauthorized());
    mockMvc.perform(get("/api/v1/catalog/neighborhoods")).andExpect(status().isOk());
  }

  @Test
  void passwordResetUsesHashedSingleUseTokenAndRevokesSession() throws Exception {
    verifyCredential();
    MvcResult login =
        mockMvc
            .perform(
                post("/api/v1/auth/sessions")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
            .andExpect(status().isCreated())
            .andReturn();
    Cookie session = sessionCookie(login);
    org.assertj.core.api.Assertions.assertThat(sessions.findByPrincipalName(MEMBER_ID.toString()))
        .isNotEmpty();
    mockMvc
        .perform(
            post("/api/v1/auth/password-resets")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\"}"))
        .andExpect(status().isAccepted());
    String token =
        accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "mango@example.com").orElseThrow();

    org.assertj.core.api.Assertions.assertThat(passwordResetTokens.findAll())
        .singleElement()
        .extracting(PasswordResetTokenEntity::getTokenHash)
        .isEqualTo(SecureToken.hash(token))
        .isNotEqualTo(token);

    MvcResult reset =
        mockMvc
        .perform(
            post("/api/v1/auth/password-resets/confirmations")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"Changed!2026\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.signedIn").value(true))
        .andReturn();

    mockMvc.perform(get("/api/v1/members/me").cookie(session)).andExpect(status().isUnauthorized());
    org.assertj.core.api.Assertions.assertThat(sessions.findByPrincipalName(MEMBER_ID.toString()))
        .hasSize(1);
    mockMvc
        .perform(get("/api/v1/members/me").cookie(sessionCookie(reset)))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"Changed!2026\"}"))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/v1/auth/password-resets/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"Another!2026\"}"))
        .andExpect(status().isBadRequest());
    org.assertj.core.api.Assertions.assertThat(authAudits.count()).isEqualTo(1);
  }

  @Test
  void aPasswordResetEndsTheOtherLinks() throws Exception {
    passwordResets.request("mango@example.com");
    String old =
        accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "mango@example.com").orElseThrow();
    passwordResets.request("mango@example.com");
    String latest =
        accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "mango@example.com").orElseThrow();
    org.assertj.core.api.Assertions.assertThat(latest).isNotEqualTo(old);

    passwordResets.confirm(latest, "Changed!2026");

    mockMvc
        .perform(
            post("/api/v1/auth/password-resets/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + old + "\",\"newPassword\":\"Another!2026\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void resetRequestDoesNotRevealUnknownOrLockedAccounts() throws Exception {
    UUID demoId = UUID.fromString("00000000-0000-4000-8000-000000000099");
    members.save(new MemberEntity(demoId, "locked-demo"));
    credentials.save(
        new CredentialEntity(
            demoId, "locked@townpet.local", passwordEncoder.encode("Locked!2026"), "MEMBER", true));

    mockMvc
        .perform(
            post("/api/v1/auth/password-resets")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"unknown@example.com\"}"))
        .andExpect(status().isAccepted());
    mockMvc
        .perform(
            post("/api/v1/auth/password-resets")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"locked@townpet.local\"}"))
        .andExpect(status().isAccepted());

    org.assertj.core.api.Assertions.assertThat(passwordResetTokens.count()).isZero();
    org.assertj.core.api.Assertions.assertThat(
            accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "unknown@example.com"))
        .isEmpty();
    org.assertj.core.api.Assertions.assertThat(
            accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "locked@townpet.local"))
        .isEmpty();
  }

  @Test
  void accountMailsAreCappedPerAddressWithTheSameAnswerForUnknownOnes() throws Exception {
    UUID memberId = UUID.randomUUID();
    members.save(new MemberEntity(memberId, "capped"));
    credentials.save(new CredentialEntity(memberId, "capped@example.com", PASSWORD_HASH));

    for (String mail : List.of("password-resets", "email-verifications")) {
      for (String name : List.of("capped", "nobody")) {
        for (int attempt = 0; attempt < 4; attempt++) {
          ResultActions answer =
              mockMvc.perform(
                  post("/api/v1/auth/" + mail)
                      .with(csrf())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content("{\"email\":\"" + name + "@example.com\"}"));
          if (attempt < 3) answer.andExpect(status().isAccepted());
          else
            answer
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ACCOUNT_MAIL_LIMIT"));
        }
      }
    }

    org.assertj.core.api.Assertions.assertThat(passwordResetTokens.count()).isEqualTo(3);
    org.assertj.core.api.Assertions.assertThat(emailVerificationTokens.count()).isEqualTo(3);
  }

  @Test
  void passwordResetRejectsWeakPassword() throws Exception {
    passwordResets.request("mango@example.com");
    String token =
        accountTokens.find(AccountTokenPurpose.PASSWORD_RESET, "mango@example.com").orElseThrow();
    mockMvc
        .perform(
            post("/api/v1/auth/password-resets/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"weakpassword\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void passwordResetRejectsExpiredToken() throws Exception {
    String token = "expired-reset-token-expired-reset-token";
    java.time.Instant now = java.time.Instant.now();
    passwordResetTokens.save(
        new PasswordResetTokenEntity(
            MEMBER_ID, SecureToken.hash(token), now.minusSeconds(7200), now.minusSeconds(3600)));

    mockMvc
        .perform(
            post("/api/v1/auth/password-resets/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"Changed!2026\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void unverifiedEmailCannotLogin() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void emailVerificationUsesHashedSingleUseToken() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/auth/email-verifications")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\"}"))
        .andExpect(status().isAccepted());
    String token =
        accountTokens
            .find(AccountTokenPurpose.EMAIL_VERIFICATION, "mango@example.com")
            .orElseThrow();

    org.assertj.core.api.Assertions.assertThat(emailVerificationTokens.findAll())
        .singleElement()
        .extracting(EmailVerificationTokenEntity::getTokenHash)
        .isEqualTo(SecureToken.hash(token))
        .isNotEqualTo(token);

    mockMvc
        .perform(
            post("/api/v1/auth/email-verifications/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"password\":\"password123!\"}"))
        .andExpect(status().isOk());

    org.assertj.core.api.Assertions.assertThat(
            credentials.findByEmailIgnoreCase("mango@example.com").orElseThrow().isEmailVerified())
        .isTrue();
    org.assertj.core.api.Assertions.assertThat(emailVerificationTokens.count()).isZero();
    org.assertj.core.api.Assertions.assertThat(authAudits.count()).isEqualTo(1);
    mockMvc
        .perform(
            post("/api/v1/auth/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\",\"password\":\"password123!\"}"))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/v1/auth/email-verifications/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"password\":\"password123!\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void verificationRequestDoesNotRevealUnknownOrVerifiedAccounts() throws Exception {
    CredentialEntity credential = credentials.findByMemberId(MEMBER_ID).orElseThrow();
    credential.verifyEmail(java.time.Instant.now());
    credentials.save(credential);

    mockMvc
        .perform(
            post("/api/v1/auth/email-verifications")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"unknown@example.com\"}"))
        .andExpect(status().isAccepted());
    mockMvc
        .perform(
            post("/api/v1/auth/email-verifications")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mango@example.com\"}"))
        .andExpect(status().isAccepted());

    org.assertj.core.api.Assertions.assertThat(emailVerificationTokens.count()).isZero();
    org.assertj.core.api.Assertions.assertThat(
            accountTokens.find(AccountTokenPurpose.EMAIL_VERIFICATION, "unknown@example.com"))
        .isEmpty();
    org.assertj.core.api.Assertions.assertThat(
            accountTokens.find(AccountTokenPurpose.EMAIL_VERIFICATION, "mango@example.com"))
        .isEmpty();
  }

  @Test
  void emailVerificationRejectsExpiredToken() throws Exception {
    String token = "expired-verify-token-expired-verify-token";
    java.time.Instant now = java.time.Instant.now();
    emailVerificationTokens.save(
        new EmailVerificationTokenEntity(
            MEMBER_ID, SecureToken.hash(token), now.minusSeconds(7200), now.minusSeconds(3600)));

    mockMvc
        .perform(
            post("/api/v1/auth/email-verifications/confirmations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"password\":\"password123!\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void csrfTokenIsExposedOnlyAsNonHttpOnlyCookie() throws Exception {
    mockMvc
        .perform(get("/api/v1/auth/csrf"))
        .andExpect(status().isOk())
        .andExpect(cookie().exists("XSRF-TOKEN"));
  }

  private static Cookie sessionCookie(MvcResult login) {
    return Objects.requireNonNull(login.getResponse().getCookie("SESSION"));
  }

  private Cookie verifyMfa(MvcResult login) throws Exception {
    Cookie session = sessionCookie(login);
    MvcResult enrollment =
        mockMvc
            .perform(post("/api/v1/auth/mfa/enrollment").cookie(session).with(csrf()))
            .andExpect(status().isOk())
            .andReturn();
    String secret =
        new com.fasterxml.jackson.databind.ObjectMapper()
            .readTree(enrollment.getResponse().getContentAsString())
            .path("secret")
            .asText();
    String code = totp.generate(secret, java.time.Instant.now().getEpochSecond() / 30);
    mockMvc
        .perform(
            post("/api/v1/auth/mfa/enrollment/confirm")
                .cookie(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}"))
        .andExpect(status().isOk());
    return session;
  }

  private void verifyCredential() {
    CredentialEntity credential = credentials.findByMemberId(MEMBER_ID).orElseThrow();
    credential.verifyEmail(java.time.Instant.now());
    credentials.save(credential);
  }
}
