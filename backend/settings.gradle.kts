pluginManagement {
    val viaductVersion: String by settings
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")

    repositories {
        maven(persistenceRepository)
        // Checked first so the local 1.2.0-SNAPSHOT viaduct Gradle plugins (application-gradle-plugin,
        // module-gradle-plugin), published via `publishToMavenLocal` in the treehouse checkout, resolve
        // from ~/.m2. Gradle resolves plugin markers the same way as regular dependencies, so this repo
        // list needs mavenLocal() too, separately from dependencyResolutionManagement below.
        // TEMPORARY: remove once Gateloom moves off the viaduct SNAPSHOT pin.
        mavenLocal()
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
    val persistenceRepository =
        file("../.local/viaduct-persistence-repository")
    repositories {
        maven(persistenceRepository)
        // Checked first so the local 1.2.0-SNAPSHOT viaduct artifacts (published via
        // `publishToMavenLocal` in the treehouse checkout) resolve from ~/.m2 instead of
        // falling through to mavenCentral(), which never hosts -SNAPSHOT coordinates.
        // TEMPORARY: remove once Gateloom moves off the viaduct SNAPSHOT pin.
        mavenLocal()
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
