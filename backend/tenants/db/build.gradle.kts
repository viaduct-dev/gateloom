plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ksp)
    alias(libs.plugins.viaduct.module)
    id("dev.viaduct.graphql-persistence") version "0.1.0-SNAPSHOT"
    kotlin("plugin.serialization") version "2.1.0"
}

dependencies {
    compileOnly("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    runtimeOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    implementation("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("javax.inject:javax.inject:1")

    implementation("dev.viaduct.persistence:runtime:0.1.0-SNAPSHOT")

    // AuthenticatedSupabaseClient/SupabaseService/GraphQLRequestContext moved to libs:db-shared
    // (a plain, non-Viaduct-module library) when tenants:auth was split out — the Viaduct module
    // plugin forbids one module depending directly on another. api(...) so app, which already
    // depends on tenants:db, keeps resolving these types without an extra explicit dependency.
    api(project(":libs:db-shared"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Logging (AccessRequestService).
    implementation("ch.qos.logback:logback-classic:1.5.21")
}

// A bare module project's own local `src/main/viaduct/schema` has no `assembleViaductCentralSchema`
// task and is missing Viaduct's builtin directive declarations (@scope, @resolver, @idOf, Node,
// DateTime, ...) that normally only exist in the app-level aggregated central schema — the module
// plugin's own prepareViaductSchemaPartition intentionally excludes them too. Point this module's
// persistence generation at the root project's already-aggregated central schema instead (same
// Gradle build, no Kotlin-level dependency implied), restricted to just this module's own types so
// it doesn't also model whatever's still left in the app project (currently DiscordServerRoleGroup).
val dbPersistentTypeNames = listOf(
    "AccessRequest", "DiscordServerRoleGroup", "ExternalGroup", "ExternalGroupAccess",
    "ExternalIdentity", "Group", "GroupMember", "ImportRequest", "OnboardingRequest", "Person",
    "SyncJob", "TenantAsset", "TenantAssetPolicy",
)

viaductPersistence {
    packageName.set("com.example.db.persistence.generated")
    centralSchemaDirectory.set(rootProject.layout.buildDirectory.dir("viaduct/centralSchema"))
    includedTypeNames.set(dbPersistentTypeNames)
    // Schema-diff stays with db: it's the only tenant that owns @db schema/persistence.
    schemaDiffUrl.set(
        providers.gradleProperty("schemaDiffUrl")
            .orElse(providers.environmentVariable("SCHEMA_DIFF_DATABASE_URL"))
            .orElse("jdbc:postgresql://127.0.0.1:54322/postgres")
    )
    schemaDiffUser.set(
        providers.gradleProperty("schemaDiffUser")
            .orElse(providers.environmentVariable("SCHEMA_DIFF_DATABASE_USER"))
            .orElse("postgres")
    )
    schemaDiffPassword.set(
        providers.gradleProperty("schemaDiffPassword")
            .orElse(providers.environmentVariable("SCHEMA_DIFF_DATABASE_PASSWORD"))
            .orElse("postgres")
    )
}

tasks.matching {
    it.name in setOf("validateViaductPersistenceSchema", "generateViaductPersistenceModel")
}.configureEach {
    dependsOn(rootProject.tasks.named("assembleViaductCentralSchema"))
}
