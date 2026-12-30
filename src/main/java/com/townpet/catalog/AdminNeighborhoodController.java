package com.townpet.catalog;

import com.townpet.common.UuidV7;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The slug is part of the town page address, so it stays once a neighborhood exists. */
@RestController
@RequestMapping("/api/admin/neighborhoods")
@PreAuthorize("hasRole('MODERATOR')")
class AdminNeighborhoodController {
  private final NeighborhoodRepository neighborhoods;
  private final NeighborhoodController catalog;

  AdminNeighborhoodController(
      NeighborhoodRepository neighborhoods, NeighborhoodController catalog) {
    this.neighborhoods = neighborhoods;
    this.catalog = catalog;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  List<NeighborhoodController.NeighborhoodResponse> create(
      @Valid @RequestBody CreateRequest request) {
    if (neighborhoods.findBySlug(request.slug()).isPresent()) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Slug already exists");
    }
    neighborhoods.saveAndFlush(
        new NeighborhoodEntity(UuidV7.randomUuid(), request.slug(), request.name().trim()));
    return catalog.listNeighborhoods();
  }

  @PutMapping("/{id}")
  @Transactional
  List<NeighborhoodController.NeighborhoodResponse> rename(
      @PathVariable UUID id, @Valid @RequestBody RenameRequest request) {
    neighborhoods
        .findById(id)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND))
        .rename(request.name().trim());
    neighborhoods.flush();
    return catalog.listNeighborhoods();
  }

  record CreateRequest(
      @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{1,79}") String slug,
      @NotBlank @Size(max = 120) String name) {}

  record RenameRequest(@NotBlank @Size(max = 120) String name) {}
}
