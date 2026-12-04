plugins {
    java
    jacoco
    checkstyle
    kotlin("jvm") version "2.2.21"
    kotlin("plugin.spring") version "2.2.21"
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.diffplug.spotless") version "7.2.1"
}

group = "ru.helpdesk"
version = "0.1.0"
description = "Сервис обработки заявок технической поддержки (Java + Kotlin)"

// Зафиксированные версии инструментов: см. docs/versions.md
kotlin {
    jvmToolchain(21)
    compilerOptions {
        // Строгая трактовка Java-аннотаций @Nullable/@NonNull (Spring) в Kotlin
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.10.1")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("io.mockk:mockk:1.14.12")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
}

tasks.bootJar {
    archiveFileName.set("helpdesk-service.jar")
}

springBoot {
    buildInfo()
}

tasks.test {
    // ./gradlew test -PunitOnly  - только быстрые модульные тесты (без Docker)
    useJUnitPlatform {
        if (project.hasProperty("unitOnly")) {
            excludeTags("integration", "e2e")
        }
    }
    jvmArgs("-XX:+EnableDynamicAgentLoading")
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
    finalizedBy(tasks.jacocoTestReport)
}

jacoco {
    toolVersion = "0.8.14"
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
    // Покрытие бизнес-логики (Java + Kotlin): служебные классы в отчёт не входят
    classDirectories.setFrom(
        files(
            classDirectories.files.map {
                fileTree(it) {
                    exclude(
                        "ru/helpdesk/HelpdeskApplication*",
                        "ru/helpdesk/config/**",
                    )
                }
            },
        ),
    )
}

checkstyle {
    toolVersion = "10.26.1"
    maxWarnings = 0
}

spotless {
    kotlin {
        target("src/**/*.kt")
        ktlint("1.7.1")
    }
}
