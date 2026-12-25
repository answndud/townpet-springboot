package com.townpet.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.TestExecutionListeners.MergeMode;

/**
 * An integration test on the whole application and PostGIS.
 *
 * <p>Every class with this annotation shares one Spring context, because starting it is what makes
 * these tests slow, and starts with a freshly migrated database. A class that adds its own
 * properties, beans or mocks gets a second context, so do that only when the test needs it.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(RecordedStatements.Configuration.class)
@ContextConfiguration(initializers = SharedDatabase.Initializer.class)
@TestExecutionListeners(
    listeners = SharedDatabase.FreshForEachClass.class,
    mergeMode = MergeMode.MERGE_WITH_DEFAULTS)
@Tag("integration")
public @interface PostgresSpringTest {}
