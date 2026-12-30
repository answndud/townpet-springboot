package com.townpet.welfare;

import com.townpet.common.CurrentMember;
import com.townpet.common.MemberOnly;
import com.townpet.member.api.PostingGuard;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/hospital-reviews")
@Validated
class HospitalReviewController {
  private final PostingGuard guard;
  private final HospitalReviewService service;

  HospitalReviewController(HospitalReviewService s, PostingGuard guard) {
    this.guard = guard;
    service = s;
  }

  @GetMapping
  List<Response> list(@RequestParam(required = false) @Size(max = 120) String hospital) {
    return service.list(hospital).stream().map(HospitalReviewController::response).toList();
  }

  @GetMapping("/{id}")
  Response get(@PathVariable UUID id) {
    return service
        .find(id)
        .map(HospitalReviewController::response)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  @PostMapping
  @MemberOnly
  @ResponseStatus(HttpStatus.CREATED)
  Response create(@CurrentMember UUID currentMemberId, @Valid @RequestBody CreateRequest r) {
    guard.post(currentMemberId, r.hospitalName(), r.address(), r.body());
    return response(
        service.create(currentMemberId, r.hospitalName(), r.address(), r.rating(), r.body()));
  }

  @PutMapping("/{id}")
  @MemberOnly
  Response update(
      @CurrentMember UUID currentMemberId,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateRequest r) {
    guard.edit(currentMemberId, r.hospitalName(), r.address(), r.body());
    return response(
        service.update(
            currentMemberId,
            id,
            r.version(),
            r.hospitalName(),
            r.address(),
            r.rating(),
            r.body()));
  }

  @DeleteMapping("/{id}")
  @MemberOnly
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@CurrentMember UUID currentMemberId, @PathVariable UUID id) {
    service.delete(currentMemberId, id);
  }

  private static Response response(HospitalReviewService.Review r) {
    return new Response(
        r.id(),
        r.authorMemberId(),
        r.hospitalName(),
        r.address(),
        r.rating(),
        r.body(),
        r.createdAt(),
        r.updatedAt(),
        r.version());
  }

  record CreateRequest(
      @NotBlank @Size(max = 160) String hospitalName,
      @NotBlank @Size(max = 240) String address,
      @Min(1) @Max(5) int rating,
      @NotBlank @Size(max = 5000) String body) {}

  record UpdateRequest(
      @NotBlank @Size(max = 160) String hospitalName,
      @NotBlank @Size(max = 240) String address,
      @Min(1) @Max(5) int rating,
      @NotBlank @Size(max = 5000) String body,
      @NotNull @Min(0) Long version) {}

  record Response(
      UUID id,
      UUID authorMemberId,
      String hospitalName,
      String address,
      int rating,
      String body,
      Instant createdAt,
      Instant updatedAt,
      long version) {}
}
