plugins {
    // Автоматически скачивает JDK 21, если он не установлен локально (Gradle toolchains)
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}

rootProject.name = "helpdesk-service"
