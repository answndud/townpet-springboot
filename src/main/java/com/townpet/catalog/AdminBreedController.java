package com.townpet.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The code is part of the lounge address, so it stays once a breed exists. */
@RestController
@RequestMapping("/api/admin/breeds")
@PreAuthorize("hasRole('MODERATOR')")
class AdminBreedController {
  private final BreedRepository breeds;

  AdminBreedController(BreedRepository breeds) {
    this.breeds = breeds;
  }

  @GetMapping
  List<BreedController.Response> list() {
    return breeds.findAllByOrderBySpeciesAscNameAsc().stream()
        .map(
            item ->
                new BreedController.Response(
                    item.getCode(), item.getSpecies(), item.getName(), item.getDescription()))
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Transactional
  List<BreedController.Response> create(@Valid @RequestBody CreateRequest request) {
    if (breeds.existsById(request.code())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Code already exists");
    }
    breeds.saveAndFlush(
        new BreedEntity(
            request.code(),
            request.species(),
            request.name().trim(),
            request.description().trim()));
    return list();
  }

  @PutMapping("/{code}")
  @Transactional
  List<BreedController.Response> update(
      @PathVariable String code, @Valid @RequestBody UpdateRequest request) {
    breeds
        .findByCode(code)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND))
        .update(request.species(), request.name().trim(), request.description().trim());
    breeds.flush();
    return list();
  }

  record CreateRequest(
      @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9-]{1,39}") String code,
      @NotNull @Pattern(regexp = "DOG|CAT|OTHER") String species,
      @NotBlank @Size(max = 80) String name,
      @NotBlank @Size(max = 500) String description) {}

  record UpdateRequest(
      @NotNull @Pattern(regexp = "DOG|CAT|OTHER") String species,
      @NotBlank @Size(max = 80) String name,
      @NotBlank @Size(max = 500) String description) {}
}
