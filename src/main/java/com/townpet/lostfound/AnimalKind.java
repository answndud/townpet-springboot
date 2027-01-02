package com.townpet.lostfound;

import java.util.List;

/** What kind of animal an alert is about: one of the animal boards. */
enum AnimalKind {
  DOG,
  CAT,
  BIRD,
  PARROT,
  TURTLE,
  LIZARD,
  SNAKE,
  AMPHIBIAN,
  REPTILE,
  SMALL_ANIMAL,
  AQUARIUM_FISH,
  ARTHROPOD_INSECT,
  /** Only for alerts written before the boards' list was used. */
  OTHER;

  /** The kinds a search for this one finds: whoever looks for a bird also wants to see parrots. */
  List<AnimalKind> including() {
    return switch (this) {
      case BIRD -> List.of(BIRD, PARROT);
      case REPTILE -> List.of(REPTILE, TURTLE, LIZARD, SNAKE);
      default -> List.of(this);
    };
  }
}
