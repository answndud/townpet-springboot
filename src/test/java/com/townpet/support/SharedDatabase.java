package com.townpet.support;

import com.townpet.support.PostgresTestContainer.Database;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;

/** Gives each class of a shared Spring context a database without the rows of earlier classes. */
final class SharedDatabase {
  private final Database database = PostgresTestContainer.migrated();
  private final AtomicBoolean used = new AtomicBoolean();

  static final class Initializer
      implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    @Override
    public void initialize(ConfigurableApplicationContext context) {
      SharedDatabase shared = new SharedDatabase();
      context.getBeanFactory().registerSingleton("sharedDatabase", shared);
      TestPropertyValues.of(
              "spring.datasource.url=" + shared.database.url(),
              "spring.datasource.username=" + shared.database.username(),
              "spring.datasource.password=" + shared.database.password(),
              // Idle connections would be reopened in the background while the database is replaced.
              "spring.datasource.hikari.minimum-idle=0")
          .applyTo(context);
    }
  }

  static final class FreshForEachClass implements TestExecutionListener {
    @Override
    public void beforeTestClass(TestContext testContext) throws SQLException {
      var context = testContext.getApplicationContext();
      SharedDatabase shared = context.getBean(SharedDatabase.class);
      RecordedStatements.clear();
      if (!shared.used.getAndSet(true)) return;
      PostgresTestContainer.replace(shared.database);
      // The replacement cut every open connection, including one a background job just gave back.
      context
          .getBean(DataSource.class)
          .unwrap(HikariDataSource.class)
          .getHikariPoolMXBean()
          .softEvictConnections();
    }

    /** Methods sign in to the same few accounts more often than one visitor may. */
    @Override
    public void beforeTestMethod(TestContext testContext) {
      testContext
          .getApplicationContext()
          .getBean(JdbcTemplate.class)
          .update("DELETE FROM security_rate_limit_window WHERE bucket = 'login-account'");
    }
  }
}
