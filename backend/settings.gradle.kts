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
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/")
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.endsWith("-SNAPSHOT")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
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
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/")
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.endsWith("-SNAPSHOT")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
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

includeViaductApplication {
    project(":")
    modulePackagePrefix("com.example")

    includeModule {
        project(":")
        modulePackageSuffix("resolvers")
    }
}
