package com.townpet.support;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Records every prepared statement of the current thread, whether it comes from Hibernate, jOOQ or
 * JdbcTemplate. MockMvc runs on the test thread, so background jobs stay out of it.
 */
public final class RecordedStatements {
  private static final ThreadLocal<List<String>> STATEMENTS =
      ThreadLocal.withInitial(ArrayList::new);

  private RecordedStatements() {}

  public static void clear() {
    STATEMENTS.get().clear();
  }

  public static List<String> all() {
    return List.copyOf(STATEMENTS.get());
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Configuration {
    @Bean
    static BeanPostProcessor recordingDataSource() {
      return new BeanPostProcessor() {
        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
          return bean instanceof DataSource source ? new RecordingDataSource(source) : bean;
        }
      };
    }
  }

  private static final class RecordingDataSource extends DelegatingDataSource {
    RecordingDataSource(DataSource target) {
      super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
      Connection target = super.getConnection();
      return (Connection)
          Proxy.newProxyInstance(
              Connection.class.getClassLoader(),
              new Class<?>[] {Connection.class},
              (proxy, method, arguments) -> {
                if (method.getName().equals("prepareStatement")) {
                  STATEMENTS.get().add((String) arguments[0]);
                }
                try {
                  return method.invoke(target, arguments);
                } catch (InvocationTargetException exception) {
                  throw exception.getCause();
                }
              });
    }
  }
}
