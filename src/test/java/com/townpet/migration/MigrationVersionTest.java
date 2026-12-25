package com.townpet.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class MigrationVersionTest {
  /** Two branches can each add the next number; Flyway would only notice with a database. */
  // Proven: written after two branches both added V070 and broke the run on main.
  @Test
  void everyMigrationHasItsOwnVersion() throws IOException {
    try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
      var versions =
          files
              .map(file -> file.getFileName().toString())
              .filter(name -> name.startsWith("V"))
              .map(name -> Integer.valueOf(name.substring(1, name.indexOf("__"))))
              .toList();
      assertThat(versions).isNotEmpty().doesNotHaveDuplicates();
    }
  }
}
