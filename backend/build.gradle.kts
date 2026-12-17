plugins {
    java
    jacoco
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "io.github.ryanputraa"
version = "0.1.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.flywaydb:flyway-core")
    runtimeOnly("com.h2database:h2")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.compilerArgs.addAll(listOf("-Xlint:all,-serial,-processing", "-Werror"))
}

tasks.jar {
    // Only the runnable Spring Boot jar is useful; skip the plain one.
    enabled = false
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Run the same tests against Postgres instead of in-memory H2:
    //   ./gradlew test -PtestDbUrl=jdbc:postgresql://localhost:5432/hermes_test -PtestDbUser=hermes -PtestDbPassword=hermes
    // The tests delete everything in that database, so point it at a throwaway one.
    providers.gradleProperty("testDbUrl").orNull?.let { url ->
        systemProperty("spring.profiles.active", "postgres")
        systemProperty("spring.datasource.url", url)
        systemProperty("spring.datasource.username", providers.gradleProperty("testDbUser").getOrElse("hermes"))
        systemProperty("spring.datasource.password", providers.gradleProperty("testDbPassword").getOrElse("hermes"))
    }
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    reports {
        xml.required = true
        html.required = true
    }
}
