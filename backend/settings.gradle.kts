pluginManagement {
    val viaductVersion: String by settings
    val remoteRepositoriesOnly =
        System.getenv("REMOTE_REPOSITORIES_ONLY").toBoolean()
    val viaductRepository = file("../.local/viaduct-repository")
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")

    repositories {
        val tenantPersistenceRepository = file("../.local/viaduct-tenant-persistence-repository")
        if (!remoteRepositoriesOnly && tenantPersistenceRepository.exists()) { maven(tenantPersistenceRepository) }
        val selectivePersistenceRepository =
            file("../.local/viaduct-persistence-selective-repository")
        if (!remoteRepositoriesOnly && selectivePersistenceRepository.exists()) {
            maven(selectivePersistenceRepository)
        }
        if (!remoteRepositoriesOnly && viaductRepository.exists()) {
            exclusiveContent {
                forRepository { maven(viaductRepository) }
                filter { includeVersionByRegex("com\\.airbnb\\.viaduct.*", ".*", "2.1.0-SNAPSHOT") }
            }
            maven(viaductRepository) {
                content { includeGroup("dev.viaduct.persistence") }
            }
        }
        if (!remoteRepositoriesOnly && persistenceRepository.exists()) {
            maven(persistenceRepository)
        }
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.startsWith("2.1.0")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/")
        gradlePluginPortal()
    }
    plugins {
        id("com.airbnb.viaduct.settings-gradle-plugin") version viaductVersion
    }
}

buildscript {
    val viaductVersion: String by settings
    fun org.gradle.api.artifacts.ConfigurationContainer.pinViaductVersions() {
        configureEach {
            resolutionStrategy.eachDependency {
                if (requested.group.startsWith("com.airbnb.viaduct")) {
                    useVersion(if (requested.group == "com.airbnb.viaduct.gradle" && requested.name == "metamodule")
                        "2.1.0-20260921.062359-3" else viaductVersion)
                }
            }
        }
    }
    configurations.pinViaductVersions()
    gradle.beforeProject {
        buildscript.configurations.pinViaductVersions()
        configurations.pinViaductVersions()
    }
}

plugins {
    id("com.airbnb.viaduct.settings-gradle-plugin")
}

val viaductVersion: String by settings

dependencyResolutionManagement {
    val remoteRepositoriesOnly =
        System.getenv("REMOTE_REPOSITORIES_ONLY").toBoolean()
    val viaductRepository = file("../.local/viaduct-repository")
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")
    repositories {
        val tenantPersistenceRepository = file("../.local/viaduct-tenant-persistence-repository")
        if (!remoteRepositoriesOnly && tenantPersistenceRepository.exists()) { maven(tenantPersistenceRepository) }
        val selectivePersistenceRepository =
            file("../.local/viaduct-persistence-selective-repository")
        if (!remoteRepositoriesOnly && selectivePersistenceRepository.exists()) {
            maven(selectivePersistenceRepository)
        }
        if (!remoteRepositoriesOnly && viaductRepository.exists()) {
            exclusiveContent {
                forRepository { maven(viaductRepository) }
                filter { includeVersionByRegex("com\\.airbnb\\.viaduct.*", ".*", "2.1.0-SNAPSHOT") }
            }
            maven(viaductRepository) {
                content { includeGroup("dev.viaduct.persistence") }
            }
        }
        if (!remoteRepositoriesOnly && persistenceRepository.exists()) {
            maven(persistenceRepository)
        }
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.startsWith("2.1.0")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/")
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

include(":support")

includeViaductApplication {
    project(":")
    modulePackagePrefix("com.example.tenants")
    includeModule { project(":tenants:core"); modulePackageSuffix("core") }
    includeModule { project(":tenants:github"); modulePackageSuffix("github") }
    includeModule { project(":tenants:asana"); modulePackageSuffix("asana") }
    includeModule { project(":tenants:discord"); modulePackageSuffix("discord") }
    includeModule { project(":tenants:google"); modulePackageSuffix("google") }
    includeModule { project(":tenants:buffer"); modulePackageSuffix("buffer") }
}
