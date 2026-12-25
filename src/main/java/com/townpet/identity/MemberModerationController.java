package com.townpet.identity;

import com.townpet.common.CurrentMember;
import com.townpet.publication.api.PublicationModeration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/moderation/users")
@PreAuthorize("hasRole('MODERATOR')")
class MemberModerationController {
  private final CredentialRepository credentials;
  private final JdbcTemplate jdbc;
  private final PublicationModeration publications;
  private final SessionRevocationService sessionRevocation;

  MemberModerationController(
      CredentialRepository credentials,
      JdbcTemplate jdbc,
      PublicationModeration publications,
      SessionRevocationService sessionRevocation) {
    this.credentials = credentials;
    this.jdbc = jdbc;
    this.publications = publications;
    this.sessionRevocation = sessionRevocation;
  }

  @PostMapping({"/hide-content", "/restore-content"})
  @Transactional
  Response content(
      @RequestBody @Valid MemberRequest request,
      @CurrentMember UUID currentMemberId,
      jakarta.servlet.http.HttpServletRequest http) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (request.memberId().equals(currentMemberId)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot target self");
    }
    String action =
        http.getRequestURI().endsWith("restore-content") ? "RESTORE_CONTENT" : "HIDE_CONTENT";
    int affected =
        publications.setAuthorContentVisibility(
            request.memberId(), action.equals("RESTORE_CONTENT"));
    recordAction(
        currentMemberId, request.memberId(), request.memberId(), action, request.reason());
    return new Response(credential.getMemberId(), action, affected);
  }

  @PostMapping("/sanction")
  @Transactional
  Response sanction(
      @RequestBody @Valid MemberRequest request, @CurrentMember UUID currentMemberId) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (request.memberId().equals(currentMemberId)) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot target self");
    }
    if ("MODERATOR".equals(credential.getRole())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Moderator cannot be sanctioned");
    }
    credential.setEnabled(false);
    credentials.saveAndFlush(credential);
    recordAction(
        currentMemberId, request.memberId(), request.memberId(), "SANCTION", request.reason());
    sessionRevocation.revokeAllAfterCommit(request.memberId());
    return new Response(credential.getMemberId(), "SANCTION", 0);
  }

  @PostMapping("/lift-sanction")
  @Transactional
  Response liftSanction(
      @RequestBody @Valid MemberRequest request, @CurrentMember UUID currentMemberId) {
    CredentialEntity credential =
        credentials
            .findByMemberId(request.memberId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    // Moderators are disabled outside this API, so it must not switch one back on.
    if (credential.isEnabled() || "MODERATOR".equals(credential.getRole())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Member is not sanctioned");
    }
    credential.setEnabled(true);
    credentials.saveAndFlush(credential);
    recordAction(
        currentMemberId, request.memberId(), request.memberId(), "LIFT_SANCTION", request.reason());
    return new Response(credential.getMemberId(), "LIFT_SANCTION", 0);
  }

  private void recordAction(
      UUID actor, UUID targetMember, UUID targetId, String action, String reason) {
    jdbc.update(
        "INSERT INTO moderation_action (id, actor_member_id, target_member_id, target_type, target_id, action, reason) VALUES (?, ?, ?, 'MEMBER', ?, ?, ?)",
        UUID.randomUUID(),
        actor,
        targetMember,
        targetId,
        action,
        reason);
  }

  record MemberRequest(
      @NotNull UUID memberId,
      @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 500)
          String reason) {}

  record Response(UUID memberId, String action, int affectedPublications) {}
}
