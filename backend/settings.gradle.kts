pluginManagement {
    val viaductVersion: String by settings
    val remoteRepositoriesOnly =
        System.getenv("REMOTE_REPOSITORIES_ONLY").toBoolean()
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")

    repositories {
        if (!remoteRepositoriesOnly && persistenceRepository.exists()) {
            maven(persistenceRepository)
        }
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.endsWith("-SNAPSHOT")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
        maven("https://viaduct-dev.github.io/viaduct-pg-persistence/")
        gradlePluginPortal()
    }
    plugins {
        id("com.airbnb.viaduct.settings-gradle-plugin") version viaductVersion
    }
}

plugins {
    id("com.airbnb.viaduct.settings-gradle-plugin")
}

val viaductVersion: String by settings

dependencyResolutionManagement {
    val remoteRepositoriesOnly =
        System.getenv("REMOTE_REPOSITORIES_ONLY").toBoolean()
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")
    repositories {
        if (!remoteRepositoriesOnly && persistenceRepository.exists()) {
            maven(persistenceRepository)
        }
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.endsWith("-SNAPSHOT")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
        maven("https://viaduct-dev.github.io/viaduct-pg-persistence/")
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            // This injects a dynamic value that your TOML can reference.
            version("viaduct", viaductVersion)
        }
    }
}

rootProject.name = "viaduct-backend"

include(":libs:resolver-support")

includeViaductApplication {
    project(":")
    modulePackagePrefix("com.example")

    includeModule {
        project(":")
        modulePackageSuffix("resolvers")
    }
}
