import java.io.ByteArrayOutputStream
import dev.viaduct.persistence.gradle.BuildEffectiveHibernateModelTask
import dev.viaduct.persistence.gradle.GenerateHibernateSchemaModelTask

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ksp)
    alias(libs.plugins.viaduct.application)
    alias(libs.plugins.viaduct.module)
    id("dev.viaduct.graphql-persistence") version "0.1.0-SNAPSHOT"
    kotlin("plugin.serialization") version "2.1.0"
    application
}

dependencies {
    implementation(project(":tenants:db"))
    implementation(project(":tenants:auth"))
    implementation(project(":tenants:buffer"))
    implementation(project(":tenants:github"))
    implementation(project(":tenants:asana"))
    implementation(project(":tenants:google"))
    implementation(project(":tenants:admin"))
    implementation(project(":tenants:user"))

    // Fat jars: api/runtime for compile-time types; runtime also provides all Viaduct
    // classes at runtime (single shadow jar avoids duplicate wiring-*.jar names in distTar).
    compileOnly("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    runtimeOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    implementation("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("javax.inject:javax.inject:1")
    testCompileOnly("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
    testImplementation("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
    testCompileOnly("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    testImplementation("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    testCompileOnly("javax.inject:javax.inject:1")

    // Ktor server (upgraded to 3.2.0 for Koin 4.x compatibility)
    implementation("io.ktor:ktor-server-core:3.2.0")
    implementation("io.ktor:ktor-server-cio:3.2.0")
    implementation("io.ktor:ktor-server-content-negotiation:3.2.0")
    implementation("io.ktor:ktor-serialization-jackson:3.2.0")
    implementation("io.ktor:ktor-server-cors:3.2.0")
    implementation("io.ktor:ktor-server-call-logging:3.2.0")

    // Kotlin and coroutines
    implementation(libs.kotlin.reflect)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    // Jackson for JSON
    implementation(libs.jackson.module.kotlin)

    // Logging
    implementation("ch.qos.logback:logback-classic:1.5.21")

    // Koin for dependency injection (upgraded to 4.1.1)
    implementation("io.insert-koin:koin-core:4.1.1")
    implementation("io.insert-koin:koin-ktor:4.1.1")
    implementation("io.insert-koin:koin-logger-slf4j:4.1.1")

    // CRaC (Coordinated Restore at Checkpoint) for fast startup
    implementation("org.crac:crac:1.5.0")

    // Supabase Kotlin client (version 3.x uses BOM)
    implementation(platform("io.github.jan-tennert.supabase:bom:3.2.5"))
    implementation("io.github.jan-tennert.supabase:postgrest-kt")
    implementation("io.github.jan-tennert.supabase:auth-kt")
    implementation(libs.ktor.client.cio)
    implementation(libs.java.jwt)

    // Pulumi Java SDK (stack programs and unit testing)
    implementation("com.pulumi:pulumi:1.13.2")
    implementation("com.pulumi:github:6.7.2")

    // Flyway, HikariCP, PostgreSQL JDBC
    implementation(libs.flyway.core)
    implementation(libs.flyway.database.postgresql)
    implementation(libs.hikaricp)
    implementation(libs.postgresql.jdbc)

    // Jakarta Mail for SMTP email sending (Mailpit in dev, Resend in prod)
    implementation("org.eclipse.angus:angus-mail:2.0.3")

    // WireMock for record/replay HTTP tests
    testImplementation("org.wiremock:wiremock:3.13.0")

    // Playwright for browser-based end-to-end tests
    testImplementation("com.microsoft.playwright:playwright:1.52.0")

    // Ktor test dependencies (upgraded to 3.2.0)
    testImplementation("io.ktor:ktor-server-test-host:3.2.0")
    testImplementation("io.ktor:ktor-client-content-negotiation:3.2.0")

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.io.mockk.jvm)
    testImplementation(libs.kotest.runner.junit)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.kotest.assertions.json)
    testImplementation(libs.hibernate.core)
    testImplementation(libs.liquibase.core)
    testImplementation(libs.liquibase.hibernate)
    implementation("dev.viaduct.persistence:runtime:0.1.0-SNAPSHOT")
    testImplementation("dev.viaduct.persistence:plugin:0.1.0-SNAPSHOT")
}

viaductPersistence {
    packageName.set("com.example.schema.model")
}

// DiscordServerRoleGroup (the one @db type that used to live here) moved into tenants:db's own
// schema alongside the ExternalGroup it relates to — a Node type and its relationship targets have
// to share one persistence-model generation pass, and tenants:db now owns every other @db type too.
// The app project has zero @db types of its own left, so its own generateViaductPersistenceModel/
// validateViaductPersistenceSchema would otherwise fall back to auto-discovering (and re-modeling)
// everything in the aggregated central schema — including tenants:db's own types a second time,
// producing duplicate Hibernate mappings/generated classes. Disable them; the plugin still needs to
// be applied here for the GenerateHibernateSchemaModelTask/BuildEffectiveHibernateModelTask classes
// used by the synthetic-fixture test tasks below.
tasks.named("generateViaductPersistenceModel") { enabled = false }
tasks.named("validateViaductPersistenceSchema") { enabled = false }

application {
    mainClass.set("com.example.CracMainKt")
}

val migrateLocal by tasks.registering(JavaExec::class) {
    description = "Apply Flyway migrations to the local Supabase database"
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.example.FlywayMigrateKt")
    dependsOn("classes")

    // Never inherit a production DATABASE_URL into the local mise workflow.
    environment(
        "DATABASE_URL",
        "postgresql://postgres:postgres@127.0.0.1:54322/postgres?sslmode=disable",
    )
}

// ── Dev Supabase (shared, idempotent start) ──────────────────────────────────
val projectRoot = rootProject.projectDir.parentFile
val startPodmanScript = projectRoot.resolve(".mise/scripts/start-podman.sh")
val supabaseScript = projectRoot.resolve(".mise/scripts/supabase.sh")

val startSupabase by tasks.registering(Exec::class) {
    workingDir = projectRoot
    // Always scoped to the dev project directory — never affects the test instance
    commandLine("bash", supabaseScript.absolutePath, "start", "--workdir",
        projectRoot.resolve("supabase").absolutePath)
    environment("SUPABASE_TELEMETRY_DISABLED", "1")
    doFirst {
        project.exec {
            commandLine("bash", startPodmanScript.absolutePath)
        }
        val socketScript = projectRoot.resolve(".mise/scripts/get-podman-socket.sh")
        if (socketScript.exists()) {
            val output = ByteArrayOutputStream()
            project.exec {
                commandLine("bash", socketScript.absolutePath)
                standardOutput = output
                isIgnoreExitValue = true
            }
            val detectedDockerHost = output.toString().trim()
            if (detectedDockerHost.isNotBlank()) {
                environment("DOCKER_HOST", detectedDockerHost)
            }
        }
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    if (name !in setOf("hibernateSchemaModelTest", "productionSchemaUpgradeIntegrationTest")) {
        dependsOn(startSupabase)
    }
    exclude("**/examples/**")
    // e2e.tests.enabled not set — E2E tests will skip themselves
    environment("SUPABASE_URL", System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321")
    environment("SUPABASE_ANON_KEY", System.getenv("SUPABASE_ANON_KEY") ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH")
    environment("SUPABASE_SERVICE_ROLE_KEY", System.getenv("SUPABASE_SERVICE_ROLE_KEY") ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz")
}

tasks.named<Test>("test") {
    exclude(
        "**/HibernateSchemaModelTest.class",
        "**/SchemaGenerationIntegrationTest.class",
        "**/ProductionSchemaUpgradeIntegrationTest.class",
    )
}

// ── Isolated test Supabase (spun up/down around E2E tests) ───────────────────
// ── E2E tests — shared Supabase, per-test data isolation ─────────────────────
// Podman's gvproxy on Apple Silicon doesn't support multiple simultaneous Supabase
// instances (host port forwarding can't be customized per-container). E2E tests use
// the same Supabase instance as unit tests but create uniquely-timestamped data and
// clean up in afterSpec, so they don't interfere with each other or with dev data.
val e2eTest by tasks.registering(Test::class) {
    description = "Run end-to-end Playwright tests (requires dev Supabase running)"
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    systemProperty("e2e.tests.enabled", "true")
    // Only include the E2E test class — Kotest uses class name for JUnit discovery
    include("**/OnboardingFlowE2ETest.class", "**/e2e/*")
    dependsOn(startSupabase, "testClasses")

    environment("SUPABASE_URL", System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321")
    environment("SUPABASE_ANON_KEY", System.getenv("SUPABASE_ANON_KEY") ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH")
    environment("SUPABASE_SERVICE_ROLE_KEY", System.getenv("SUPABASE_SERVICE_ROLE_KEY") ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz")
    environment("SMTP_HOST", System.getenv("SMTP_HOST") ?: "127.0.0.1")
    environment("SMTP_PORT", System.getenv("SMTP_PORT") ?: "1025")
    environment("SUPABASE_PUBLIC_URL", System.getenv("SUPABASE_PUBLIC_URL") ?: "http://localhost:10001")
    // URL of the running frontend app — set to ngrok URL when using built static app
    environment("E2E_APP_URL", System.getenv("E2E_APP_URL") ?: "http://localhost:5173")
    // GraphQL API calls from the test JVM go directly to the backend (bypasses ngrok)
    environment("E2E_GRAPHQL_URL", System.getenv("E2E_GRAPHQL_URL") ?: "http://localhost:10000/graphql")
    environment("E2E_API_URL", System.getenv("E2E_API_URL") ?: "http://localhost:10000/graphql")
}

val installPlaywrightBrowsers by tasks.registering(JavaExec::class) {
    description = "Install the Chromium browser used by the Playwright E2E tests"
    group = "verification"
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.microsoft.playwright.CLI")
    args("install", "chromium")
}

tasks.withType<JavaExec> {
    jvmArgs = listOf(
        "--add-opens", "java.base/java.lang=ALL-UNNAMED"
    )
}

// Build the React frontend and copy the output into backend resources so
// `./gradlew run` serves the full app from a single port.
// Only runs if the frontend source exists (skips in CI environments without Node).
val buildFrontend by tasks.registering(Exec::class) {
    val frontendDir = rootProject.projectDir.parentFile // project root
    val distDir = file("src/main/resources/static")
    onlyIf { file("$frontendDir/package.json").exists() }
    workingDir = frontendDir
    commandLine("npm", "run", "build", "--", "--outDir",
        distDir.absolutePath, "--emptyOutDir")
    isIgnoreExitValue = false
}

// Make processResources depend on buildFrontend so the static files are
// included in the jar when building, but only if the task is explicitly
// triggered (not on every compile).
// To build with frontend: ./gradlew run -PincludeFrontend
if (project.hasProperty("includeFrontend")) {
    tasks.named("processResources") {
        dependsOn(buildFrontend)
    }
}

// Bundle migrations into the JAR under db/migration so Flyway can load them
// from the classpath without needing the files on disk at runtime.
sourceSets["main"].resources.srcDir(rootProject.projectDir.parentFile.resolve("schema"))

val fixtureRelationshipConfigFile = layout.projectDirectory.file("src/main/viaduct/persistence-relationships.yaml")

val generateSchemaGenerationTestModel =
    tasks.register<GenerateHibernateSchemaModelTask>("generateSchemaGenerationTestModel") {
        dependsOn("assembleViaductCentralSchema")
        centralSchemaDirectory.set(layout.buildDirectory.dir("viaduct/centralSchema"))
        outputDirectory.set(layout.buildDirectory.dir("generated/schema-generation-test-model"))
        packageName.set("com.example.schema.fixture")
        relationshipConfigFile.from(fixtureRelationshipConfigFile)
    }

sourceSets["test"].kotlin.srcDir(
    layout.buildDirectory.dir("generated/schema-generation-test-model/kotlin")
)
sourceSets["test"].resources.srcDir(
    layout.buildDirectory.dir("generated/schema-generation-test-model/resources")
)
tasks.named("compileTestKotlin") {
    dependsOn(generateSchemaGenerationTestModel)
}
tasks.matching { it.name == "kspTestKotlin" }.configureEach {
    dependsOn(generateSchemaGenerationTestModel)
}
tasks.named("processTestResources") {
    dependsOn(generateSchemaGenerationTestModel)
}

val buildSchemaGenerationTestEffectiveModel =
    tasks.register<BuildEffectiveHibernateModelTask>("buildSchemaGenerationTestEffectiveModel")
        .also { provider ->
            val task = provider.get()
                task.dependsOn("testClasses")
                task.centralSchemaDirectory.set(layout.buildDirectory.dir("viaduct/centralSchema"))
                task.includedTypeNames.set(emptyList())
                task.relationshipConfigFile.from(fixtureRelationshipConfigFile)
                task.mappingFile.set(
            layout.buildDirectory.file(
                "generated/schema-generation-test-model/resources/META-INF/orm.xml"
            )
                )
                task.modelClasspath.from(sourceSets["test"].runtimeClasspath)
                task.packageName.set("com.example.schema.fixture")
                task.outputDirectory.set(
            layout.buildDirectory.dir("generated/schema-generation-test-effective-model")
                )
        }

val buildCustomizedSchemaGenerationTestEffectiveModel =
    tasks.register<BuildEffectiveHibernateModelTask>(
        "buildCustomizedSchemaGenerationTestEffectiveModel"
    ).also { provider ->
        val task = provider.get()
            task.dependsOn("testClasses")
            task.centralSchemaDirectory.set(layout.buildDirectory.dir("viaduct/centralSchema"))
            task.includedTypeNames.set(emptyList())
            task.relationshipConfigFile.from(fixtureRelationshipConfigFile)
            task.mappingFile.set(
            layout.buildDirectory.file(
                "generated/schema-generation-test-model/resources/META-INF/orm.xml"
            )
            )
            task.modelClasspath.from(sourceSets["test"].runtimeClasspath)
            task.packageName.set("com.example.schema.fixture")
            task.physicalNamingStrategyClassName.set("com.example.PrefixedPhysicalNamingStrategy")
            task.metadataCustomizerClassNames.add("com.example.NoOpHibernateMetadataCustomizer")
            task.outputDirectory.set(
            layout.buildDirectory.dir("generated/schema-generation-test-customized-model")
            )
    }

tasks.register<Test>("hibernateSchemaModelTest") {
    group = "verification"
    description = "Run convention-first Hibernate schema model tests without starting Supabase."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath +
        files(buildSchemaGenerationTestEffectiveModel.map { it.outputDirectory })
    useJUnitPlatform()
    include("**/HibernateSchemaModelTest.class")
    dependsOn(
        buildSchemaGenerationTestEffectiveModel,
        buildCustomizedSchemaGenerationTestEffectiveModel,
    )
}

tasks.register<Test>("schemaGenerationIntegrationTest") {
    group = "verification"
    description = "Generate a database from GraphQL and query it through Supabase pg_graphql."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath +
        files(buildSchemaGenerationTestEffectiveModel.map { it.outputDirectory })
    useJUnitPlatform()
    include("**/SchemaGenerationIntegrationTest.class")
    dependsOn(buildSchemaGenerationTestEffectiveModel)
}

tasks.register<Test>("productionSchemaUpgradeIntegrationTest") {
    group = "verification"
    description = "Upgrade a disposable database from the production Flyway schema and verify its data."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform()
    include("**/ProductionSchemaUpgradeIntegrationTest.class")
    systemProperty("production.schema.upgrade.test.enabled", "true")
    dependsOn("testClasses")
}
