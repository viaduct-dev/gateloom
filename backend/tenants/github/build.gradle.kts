plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ksp)
    alias(libs.plugins.viaduct.module)
    kotlin("plugin.serialization") version "2.1.0"
}

dependencies {
    implementation(project(":libs:db-shared"))

    compileOnly("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    runtimeOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    implementation("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("javax.inject:javax.inject:1")

    // DbClient (PendingImportRequestsResolver).
    implementation("dev.viaduct.persistence:runtime:0.1.0-SNAPSHOT")

    // Pulumi automation API driving the GitHub org/team sync stack programs.
    implementation("com.pulumi:pulumi:1.13.2")
    implementation("com.pulumi:github:6.7.2")

    // GitHubOrgClient's REST calls to the GitHub API.
    implementation(libs.ktor.client.cio)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    implementation("ch.qos.logback:logback-classic:1.5.21")
}
