import java.io.ByteArrayOutputStream
import com.example.crud.GenerateSchemaCrudTask
import com.example.crud.SchemaDiffTask

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ksp)
    alias(libs.plugins.viaduct.application)
    alias(libs.plugins.viaduct.module)
    kotlin("plugin.serialization") version "2.1.0"
    application
}

viaductApplication {
    modulePackagePrefix.set("com.example")
}

viaductModule {
    modulePackageSuffix.set("resolvers")
}

dependencies {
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

    // jOOQ, Flyway, HikariCP, PostgreSQL JDBC
    implementation(libs.jooq)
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

    // buildSrc classes available in tests (e.g. SchemaParser)
    testImplementation(files("buildSrc/build/libs/buildSrc.jar"))

    // Ktor test dependencies (upgraded to 3.2.0)
    testImplementation("io.ktor:ktor-server-test-host:3.2.0")
    testImplementation("io.ktor:ktor-client-content-negotiation:3.2.0")

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.io.mockk.jvm)
    testImplementation(libs.kotest.runner.junit)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.kotest.assertions.json)
}

application {
    mainClass.set("com.example.CracMainKt")
}

// ── Dev Supabase (shared, idempotent start) ──────────────────────────────────
val bundledSupabaseGo = rootProject.projectDir.parentFile
    .resolve(".local/share/supabase/supabase-go")
val userSupabaseGo = File(System.getProperty("user.home"))
    .resolve(".local/share/supabase/supabase-go")
val supabaseBinary = System.getenv("SUPABASE_GO_BINARY")
    ?: userSupabaseGo.takeIf { it.canExecute() }?.absolutePath
    ?: bundledSupabaseGo.takeIf { it.canExecute() }?.absolutePath
    ?: "supabase"

val startSupabase by tasks.registering(Exec::class) {
    workingDir = rootProject.projectDir.parentFile
    // Always scoped to the dev project directory — never affects the test instance
    commandLine(supabaseBinary, "start", "--workdir",
        rootProject.projectDir.parentFile.resolve("supabase").absolutePath)
    environment("SUPABASE_TELEMETRY_DISABLED", "1")
    doFirst {
        val existingDockerHost = System.getenv("DOCKER_HOST")
        val existingSocketExists = existingDockerHost
            ?.removePrefix("unix://")
            ?.let { File(it).exists() }
            ?: false
        if (existingDockerHost.isNullOrBlank() || !existingSocketExists) {
            val socketScript = rootProject.projectDir.parentFile.resolve(".mise/scripts/get-podman-socket.sh")
            if (socketScript.exists()) {
                val output = ByteArrayOutputStream()
                project.exec {
                    commandLine("bash", socketScript.absolutePath)
                    standardOutput = output
                    isIgnoreExitValue = true
                }
                val detectedDockerHost = output.toString().trim()
                val dockerHost = listOf(
                    detectedDockerHost,
                    "unix:///tmp/claude-501/podman/podman-machine-default-api.sock",
                    "unix:///tmp/podman/podman-machine-default-api.sock"
                ).firstOrNull { candidate ->
                    candidate.isNotBlank() && File(candidate.removePrefix("unix://")).exists()
                } ?: detectedDockerHost
                if (dockerHost.isNotBlank()) {
                    environment("DOCKER_HOST", dockerHost)
                }
            }
        }
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    dependsOn(startSupabase)
    exclude("**/examples/**")
    useJUnitPlatform()
    // e2e.tests.enabled not set — E2E tests will skip themselves
    environment("SUPABASE_URL", System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321")
    environment("SUPABASE_ANON_KEY", System.getenv("SUPABASE_ANON_KEY") ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH")
    environment("SUPABASE_SERVICE_ROLE_KEY", System.getenv("SUPABASE_SERVICE_ROLE_KEY") ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz")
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

// ── Schema-driven CRUD generator ─────────────────────────────────────────────
val generateSchemaCrud = tasks.register<GenerateSchemaCrudTask>("generateSchemaCrud") {
    schemaDir.set(file("src/main/viaduct/schema"))
    outputDir.set(layout.buildDirectory.dir("generated/crud"))
    basePackage.set("com.example.resolvers")
    migrationsDir.set(rootProject.file("../schema/migrations/core").absolutePath)
}

// Add the generated sources to the main source set so they compile with the app.
sourceSets["main"].kotlin.srcDir(layout.buildDirectory.dir("generated/crud"))
tasks.named("compileKotlin") { dependsOn(generateSchemaCrud) }
tasks.matching { it.name == "kspKotlin" }.configureEach { dependsOn(generateSchemaCrud) }

// ── Schema-diff spike (review-only; never wired into compileKotlin) ─────────
// See docs: "Schema-Driven CRUD Engine" design doc, Section 4, "Toy Table First" plan.
// Deliberately not a dependency of any other task — run explicitly with `./gradlew schemaDiff`.
tasks.register<SchemaDiffTask>("schemaDiff") {
    schemaDir.set(file("spike/schema-diff/toy-schema"))
    beforeMigrationFiles.setFrom(fileTree("spike/schema-diff/toy-migrations") { include("*.sql") })
    outputFile.set(layout.buildDirectory.file("schema-diff/review.sql"))
}
