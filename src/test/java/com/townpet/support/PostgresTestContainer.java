package com.townpet.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * One PostGIS container for the whole test JVM. The migrations run once, into a template database;
 * every caller gets its own copy of it, which takes a fraction of a second.
 *
 * <p>Most tests should use {@link PostgresSpringTest}, which also shares the Spring context.
 */
public final class PostgresTestContainer {
  private static final String MIGRATED = "townpet";
  private static final String EMPTY = "townpet_empty";
  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(
              DockerImageName.parse("postgis/postgis:18-3.6").asCompatibleSubstituteFor("postgres"))
          .withDatabaseName(MIGRATED)
          .withUsername("townpet_app")
          .withPassword("townpet_test")
          .withCopyFileToContainer(
              MountableFile.forClasspathResource("postgres-extensions.sql"),
              "/docker-entrypoint-initdb.d/001_extensions.sql");
  private static final AtomicInteger NEXT_DATABASE = new AtomicInteger();

  static {
    // Stopped by Testcontainers' resource reaper when the test JVM exits.
    POSTGRES.start();
    administer("CREATE DATABASE " + EMPTY + " TEMPLATE " + MIGRATED);
    Flyway.configure()
        .dataSource(url(MIGRATED), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    useCheapPasswordHashes();
  }

  private PostgresTestContainer() {}

  /**
   * The demo accounts have production-strength hashes, which cost every login a quarter second.
   * Here each of them, the moderator too, signs in with {@code townpet-demo-123!}.
   */
  private static void useCheapPasswordHashes() {
    try (Connection connection =
            DriverManager.getConnection(
                url(MIGRATED), POSTGRES.getUsername(), POSTGRES.getPassword());
        PreparedStatement update =
            connection.prepareStatement("UPDATE identity_credential SET password_hash = ?")) {
      update.setString(1, new BCryptPasswordEncoder(4).encode("townpet-demo-123!"));
      update.executeUpdate();
    } catch (SQLException exception) {
      throw new IllegalStateException("Could not prepare the demo accounts", exception);
    }
  }

  /** A new database with every migration applied. */
  public static Database migrated() {
    return copyOf(MIGRATED);
  }

  /** A new database with the extensions but without any migration. */
  public static Database empty() {
    return copyOf(EMPTY);
  }

  /** Points a context that is not shared at a new database of its own. */
  public static void register(DynamicPropertyRegistry registry) {
    Database database = migrated();
    registry.add("spring.datasource.url", database::url);
    registry.add("spring.datasource.username", database::username);
    registry.add("spring.datasource.password", database::password);
  }

  /** Puts a freshly migrated database in the place of this one, which stays under another name. */
  static void replace(Database database) {
    administer(
        "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '"
            + database.name()
            + "'",
        "ALTER DATABASE " + database.name() + " RENAME TO " + nextName(),
        "CREATE DATABASE " + database.name() + " TEMPLATE " + MIGRATED);
  }

  private static Database copyOf(String template) {
    String name = nextName();
    administer("CREATE DATABASE " + name + " TEMPLATE " + template);
    return new Database(name, url(name), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private static String nextName() {
    return "townpet_test_" + NEXT_DATABASE.incrementAndGet();
  }

  private static void administer(String... statements) {
    // A template must have no open connections, so administer through "postgres".
    try (Connection connection =
            DriverManager.getConnection(
                url("postgres"), POSTGRES.getUsername(), POSTGRES.getPassword());
        Statement statement = connection.createStatement()) {
      for (String sql : statements) statement.execute(sql);
    } catch (SQLException exception) {
      throw new IllegalStateException("Could not prepare a test database", exception);
    }
  }

  private static String url(String database) {
    return "jdbc:postgresql://"
        + POSTGRES.getHost()
        + ":"
        + POSTGRES.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT)
        + "/"
        + database;
  }

  public record Database(String name, String url, String username, String password) {
    public Connection open() throws SQLException {
      return DriverManager.getConnection(url, username, password);
    }
  }
}
