pluginManagement {
    val viaductVersion: String by settings
    val remoteRepositoriesOnly =
        System.getenv("REMOTE_REPOSITORIES_ONLY").toBoolean()
    val viaductRepository = file("../.local/viaduct-repository")
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")

    repositories {
        System.getenv("PERSISTENCE_MAVEN_REPOSITORY")?.let { repository ->
            exclusiveContent {
                forRepository { maven(repository) }
                filter { includeGroupByRegex("dev\\.viaduct\\.persistence.*"); includeGroup("dev.viaduct.pg-persistence") }
            }
        }
        System.getenv("VIADUCT_MAVEN_REPOSITORY")?.let { repository ->
            exclusiveContent {
                forRepository { maven(repository) }
                filter { includeGroupByRegex("com\\.airbnb\\.viaduct.*") }
            }
        }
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
        if (viaductVersion.endsWith("-SNAPSHOT") ||
            Regex(".*-\\d{8}\\.\\d{6}-\\d+$").matches(viaductVersion)) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
        maven("https://central.sonatype.com/repository/maven-snapshots/") {
            content { includeGroupByRegex("dev\\.viaduct.*") }
        }
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/")
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.airbnb.viaduct.settings-gradle-plugin") version viaductVersion
        id("dev.viaduct.pg-persistence") version providers.gradleProperty("persistenceVersion").get()
    }
}

buildscript {
    val viaductVersion: String by settings
    val persistenceVersion: String by settings
    fun org.gradle.api.artifacts.ConfigurationContainer.pinBackendVersions() {
        configureEach {
            resolutionStrategy.eachDependency {
                if (requested.group.startsWith("com.airbnb.viaduct")) {
                    // Retain the deployed 2.1 build's metamodule workaround. Viaduct 3 and later
                    // publishes a coherent plugin set and uses one version throughout.
                    useVersion(
                        if (viaductVersion == "2.1.0-20260922.061944-33" &&
                            requested.group == "com.airbnb.viaduct.gradle" && requested.name == "metamodule")
                            "2.1.0-20260921.062359-3" else viaductVersion,
                    )
                } else if (requested.group.startsWith("dev.viaduct.persistence") ||
                    requested.group == "dev.viaduct.pg-persistence") {
                    useVersion(persistenceVersion)
                    because("Keep the persistence plugin and all runtime modules on the pinned build")
                }
            }
        }
    }
    configurations.pinBackendVersions()
    gradle.beforeProject {
        buildscript.configurations.pinBackendVersions()
        configurations.pinBackendVersions()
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
        System.getenv("PERSISTENCE_MAVEN_REPOSITORY")?.let { repository ->
            exclusiveContent {
                forRepository { maven(repository) }
                filter { includeGroupByRegex("dev\\.viaduct\\.persistence.*"); includeGroup("dev.viaduct.pg-persistence") }
            }
        }
        System.getenv("VIADUCT_MAVEN_REPOSITORY")?.let { repository ->
            exclusiveContent {
                forRepository { maven(repository) }
                filter { includeGroupByRegex("com\\.airbnb\\.viaduct.*") }
            }
        }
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
        if (viaductVersion.endsWith("-SNAPSHOT") ||
            Regex(".*-\\d{8}\\.\\d{6}-\\d+$").matches(viaductVersion)) {
            maven("https://central.sonatype.com/repository/maven-snapshots/")
        }
        maven("https://central.sonatype.com/repository/maven-snapshots/") {
            content { includeGroupByRegex("dev\\.viaduct.*") }
        }
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/")
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            // This injects a dynamic value that your TOML can reference.
            version("viaduct", viaductVersion)
            if (viaductVersion.substringBefore(".").toInt() >= 3) {
                version("kotlin", "2.3.21")
                version("ksp", "2.3.7")
            }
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
