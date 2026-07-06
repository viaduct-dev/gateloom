plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("com.graphql-java:graphql-java:26.0")
    implementation("org.antlr:ST4:4.3.1")
    // Schema-diff spike: DSLContext.meta(String) parses DDL and builds an interpreted
    // org.jooq.Meta with no live database connection. jooq-meta-extensions/DDLDatabase/H2
    // are NOT needed for this — plain org.jooq:jooq already exposes meta(String...) and
    // Meta.migrateTo(Meta).
    implementation("org.jooq:jooq:3.19.18")
}
