plugins {
    `java-library`
    `java-test-fixtures`
    alias(libs.plugins.kotlinJvm)
    kotlin("plugin.serialization")
}

dependencies {
    add(
        if (libs.versions.viaduct.get().substringBefore(".").toInt() >= 3) "api" else "compileOnly",
        "com.airbnb.viaduct:api:${libs.versions.viaduct.get()}",
    )
    compileOnly("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    runtimeOnly("com.airbnb.viaduct:buildtime:${libs.versions.viaduct.get()}")
    api("com.airbnb.viaduct:runtime:${libs.versions.viaduct.get()}")
    compileOnly("javax.inject:javax.inject:1")

    api("io.ktor:ktor-server-core:3.2.0")
    api("io.ktor:ktor-server-cio:3.2.0")
    api("io.ktor:ktor-server-content-negotiation:3.2.0")
    api("io.ktor:ktor-serialization-jackson:3.2.0")
    api("io.ktor:ktor-server-cors:3.2.0")
    api("io.ktor:ktor-server-call-logging:3.2.0")

    api(libs.kotlin.reflect)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")

    api(libs.jackson.module.kotlin)

    api("ch.qos.logback:logback-classic:1.5.21")

    api("io.insert-koin:koin-core:4.1.1")
    api("io.insert-koin:koin-ktor:4.1.1")
    api("io.insert-koin:koin-logger-slf4j:4.1.1")

    api("org.crac:crac:1.5.0")

    api(platform("io.github.jan-tennert.supabase:bom:3.2.5"))
    api("io.github.jan-tennert.supabase:auth-kt")
    api(libs.ktor.client.cio)
    api(libs.java.jwt)

    api("com.pulumi:pulumi:1.13.2")
    api("com.pulumi:github:6.7.2")

    api(libs.flyway.core)
    api(libs.flyway.database.postgresql)
    api(libs.hikaricp)
    api(libs.postgresql.jdbc)

    api("org.eclipse.angus:angus-mail:2.0.3")




    api(files(rootProject.tasks.named("generateViaductGRTs")))
    api("dev.viaduct.persistence:runtime:${property("persistenceVersion")}")
}

dependencies {
    testImplementation(libs.kotest.runner.junit)
    testImplementation(libs.kotest.assertions.core)
}
tasks.withType<Test>().configureEach { useJUnitPlatform() }
