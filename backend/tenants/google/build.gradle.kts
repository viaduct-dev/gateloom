plugins {
    alias(libs.plugins.kotlinJvm)
    kotlin("plugin.serialization")
    alias(libs.plugins.ksp)
    alias(libs.plugins.viaduct.module)
    id("dev.viaduct.pg-persistence")
}

dependencies {
    implementation(project(":support"))
    implementation("com.airbnb.viaduct:api:${libs.versions.viaduct.get()}")
}

dependencies {
    testImplementation(testFixtures(project(":support")))
    testImplementation(libs.kotest.runner.junit)
    testImplementation(libs.kotest.assertions.core)
}
tasks.withType<Test>().configureEach { useJUnitPlatform() }
