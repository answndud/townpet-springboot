import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.gradle.jvm.toolchain.JavaLanguageVersion
import net.ltgt.gradle.errorprone.errorprone

plugins {
    java
    id("org.springframework.boot") version "4.2.1"
    id("io.spring.dependency-management") version "1.1.7"
    id("net.ltgt.errorprone") version "4.4.0"
}

group = "com.townpet"
version = "0.1.0-SNAPSHOT"
description = "TownPet Spring Boot community platform"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

configurations {
  compileOnly {
    extendsFrom(configurations.annotationProcessor.get())
  }
}

// MinIO and Error Prone bring a Guava with a known HIGH vulnerability, also on the
// annotation processor path, which the constraints below do not reach.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "com.google.guava" && requested.name == "guava") {
            useVersion("33.8.0-jre")
            because("security fixes")
        }
    }
}

dependencyLocking {
    lockAllConfigurations()
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.modulith:spring-modulith-bom:2.2.0")
    }
}

dependencies {
    // MinIO 8.6.0 asks for older versions with known vulnerabilities.
    constraints {
        implementation("org.bouncycastle:bcprov-jdk18on:1.87")
        implementation("org.xerial.snappy:snappy-java:1.1.10.13")
    }

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("io.minio:minio:8.6.0")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-jooq")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-session-jdbc")
    implementation("org.springframework.modulith:spring-modulith-starter-core")
    implementation("org.springframework.modulith:spring-modulith-events-jdbc")
    implementation("org.springframework.modulith:spring-modulith-events-jackson")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")

    runtimeOnly("org.postgresql:postgresql:42.7.15")
    developmentOnly("com.h2database:h2")

    errorprone("com.google.errorprone:error_prone_core:2.54.0")
    errorprone("com.uber.nullaway:nullaway:0.14.4")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework.modulith:spring-modulith-starter-test")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")
    testRuntimeOnly("com.h2database:h2")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
    options.errorprone {
        disableWarningsInGeneratedCode.set(true)
        option("NullAway:AnnotatedPackages", "com.townpet")
    }
}

tasks.named<JavaCompile>("compileJava") {
    options.errorprone.error("NullAway")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // OpenApiContractTest reads the spec by path, so editing it must re-run the tests.
    inputs.dir("api/openapi").withPropertyName("openApiSpec").optional()
    testLogging {
        events(TestLogEvent.FAILED, TestLogEvent.SKIPPED)
    }
}

val testSourceSet = sourceSets.named("test")
// Keep the default test task as the fast suite so existing local commands
// still work. Database-backed tests carry @Tag("integration") and run in
// integrationTest, so a new integration test is picked up without editing this file.
tasks.named<Test>("test") {
    useJUnitPlatform {
        excludeTags("integration")
    }
}

fun registerVerificationTestTask(name: String, descriptionText: String) {
    tasks.register<Test>(name) {
        group = "verification"
        description = descriptionText
        testClassesDirs = testSourceSet.get().output.classesDirs
        classpath = testSourceSet.get().runtimeClasspath
        useJUnitPlatform()
    }
}

registerVerificationTestTask("integrationTest", "Runs integration tests.")
registerVerificationTestTask("modulithTest", "Runs Spring Modulith architecture tests.")
registerVerificationTestTask("migrationTest", "Runs database migration tests.")
registerVerificationTestTask("performanceTest", "Runs controlled performance tests.")
tasks.named<Test>("integrationTest") {
    useJUnitPlatform {
        includeTags("integration")
    }
    // CI splits the classes over several runners with -PintegrationShard=1/4. A shard leaves out
    // the classes of the others, so a class this scan misses runs everywhere instead of nowhere.
    providers.gradleProperty("integrationShard").orNull?.let { shard ->
        val (index, count) = shard.split("/").map(String::toInt)
        require(index in 1..count) { "integrationShard must look like 1/4" }
        val sources = file("src/test/java")
        val marks = listOf("@Tag(\"integration\")", "@PostgresSpringTest")
        val classes = sources.walk()
            .filter { it.extension == "java" && !it.path.contains("/support/") }
            .map { it to it.readText() }
            .filter { (_, text) -> marks.any { it in text } }
            // Classes that start their own server come first, so that they land in different shards.
            .sortedWith(compareBy({ "@SpringBootTest" !in it.second }, { it.first.path }))
            .map { (source) ->
                source.relativeTo(sources).path.removeSuffix(".java").replace(File.separatorChar, '.')
            }
            .toList()
        filter {
            classes.filterIndexed { position, _ -> position % count != index - 1 }
                .forEach { excludeTestsMatching(it) }
        }
    }
}
tasks.named<Test>("modulithTest") {
    filter {
        includeTestsMatching("com.townpet.architecture.*")
    }
}
tasks.named<Test>("migrationTest") {
    filter {
        includeTestsMatching("com.townpet.platform.*")
    }
}
tasks.named<Test>("performanceTest") {
    filter {
        includeTestsMatching("com.townpet.performance.*")
    }
}

tasks.register("releaseCheck") {
    group = "verification"
    description = "Runs the fast unit suite and every integration test once."
    dependsOn("test", "integrationTest")
}

tasks.named("check") {
    dependsOn(tasks.named("integrationTest"))
}
