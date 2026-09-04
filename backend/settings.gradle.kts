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
            maven("https://central.sonatype.com/repository/maven-snapshots/") {
                // dev.viaduct.persistence is under active local development; resolve it
                // only from mavenLocal/persistenceRepository above, never a remote snapshot
                // that can drift out from under a local build mid-session.
                content {
                    excludeGroup("dev.viaduct.persistence")
                    excludeGroup("dev.viaduct.graphql-persistence")
                }
            }
        }
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/") {
            content {
                excludeGroup("dev.viaduct.persistence")
                excludeGroup("dev.viaduct.graphql-persistence")
            }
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
        if (!remoteRepositoriesOnly) {
            mavenLocal()
        }
        if (viaductVersion.endsWith("-SNAPSHOT")) {
            maven("https://central.sonatype.com/repository/maven-snapshots/") {
                // dev.viaduct.persistence is under active local development; resolve it
                // only from mavenLocal/persistenceRepository above, never a remote snapshot
                // that can drift out from under a local build mid-session.
                content {
                    excludeGroup("dev.viaduct.persistence")
                    excludeGroup("dev.viaduct.graphql-persistence")
                }
            }
        }
        maven("https://viaduct-dev.github.io/viaduct-graphql-persistence/") {
            content {
                excludeGroup("dev.viaduct.persistence")
                excludeGroup("dev.viaduct.graphql-persistence")
            }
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

include(":libs:db-shared")
include(":tenants:db")
include(":tenants:auth")
include(":tenants:buffer")
include(":tenants:github")
include(":tenants:asana")
include(":tenants:google")
include(":tenants:admin")
include(":tenants:user")

includeViaductApplication {
    project(":")
    modulePackagePrefix("com.example")

    includeModule {
        project(":")
        modulePackageSuffix("resolvers")
    }

    includeModule {
        project(":tenants:db")
        modulePackageSuffix("db")
    }

    includeModule {
        project(":tenants:auth")
        modulePackageSuffix("auth")
    }

    includeModule {
        project(":tenants:buffer")
        modulePackageSuffix("buffer")
    }

    includeModule {
        project(":tenants:github")
        modulePackageSuffix("github")
    }

    includeModule {
        project(":tenants:asana")
        modulePackageSuffix("asana")
    }

    includeModule {
        project(":tenants:google")
        modulePackageSuffix("google")
    }

    includeModule {
        project(":tenants:admin")
        modulePackageSuffix("admin")
    }

    includeModule {
        project(":tenants:user")
        modulePackageSuffix("user")
    }
}
