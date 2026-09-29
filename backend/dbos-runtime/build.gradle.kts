plugins {
    `java-library`
}

val pgPersistenceVersion: String by project

dependencies {
    compileOnly("dev.viaduct.persistence:runtime:$pgPersistenceVersion")
    implementation("dev.viaduct.persistence:dbos:$pgPersistenceVersion")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}
