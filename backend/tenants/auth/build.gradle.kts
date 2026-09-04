plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.ksp)
    alias(libs.plugins.viaduct.module)
}

dependencies {
    // AuthService needs AuthenticatedSupabaseClient/SupabaseService/GraphQLRequestContext.
    // The Viaduct module plugin forbids a module depending directly on another module
    // (tenants:db), so these live in libs:db-shared, a plain non-Viaduct-module library instead.
    implementation(project(":libs:db-shared"))

    compileOnly("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    runtimeOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    implementation("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("javax.inject:javax.inject:1")

    // Supabase auth-kt for UserInfo (token verification result type).
    implementation(platform("io.github.jan-tennert.supabase:bom:3.2.5"))
    implementation("io.github.jan-tennert.supabase:auth-kt")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.io.mockk.jvm)
    testImplementation(libs.kotest.runner.junit)
    testImplementation(libs.kotest.assertions.core)
}

tasks.withType<Test> {
    useJUnitPlatform()
}
