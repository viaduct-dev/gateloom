package com.example

import dev.viaduct.persistence.hibernate.*
import dev.viaduct.persistence.model.PersistenceModelPolicy
import dev.viaduct.persistence.model.PersistenceModelBuilder
import dev.viaduct.persistence.model.discoverPersistentTypeNames
import dev.viaduct.persistence.pggraphql.overlay.PgGraphqlOverlay
import dev.viaduct.persistence.postgresql.PostgresqlOverlay
import java.io.File
import viaduct.graphql.schema.graphqljava.extensions.ViaductSchemaFactory

/** Isolated HBM fixtures for schema generation and consumer customization regressions. */
fun main(args: Array<String>) {
    val schemaFiles = File("build/viaduct/centralSchema").walkTopDown()
        .filter { it.isFile && it.extension == "graphqls" }.toList()
    val schema = ViaductSchemaFactory.fromTypeDefinitionRegistry(schemaFiles)
    val model = PersistenceModelBuilder().build(
        schema,
        discoverPersistentTypeNames(schemaFiles.filterNot { it.name.endsWith(".notable.graphqls") }, schema),
        PersistenceModelPolicy(unidirectionalTargetForeignKeyFields = setOf("Group.members")),
    )
    val generated = File("build/generated/schema-generation-test-model")
    if (args.single() == "generate") {
        HibernateSchemaModelWriter().write(model, generated, "com.example.schema.fixture")
        return
    }
    val custom = args.single() == "custom"
    val output = File("build/generated/schema-generation-test-${if (custom) "customized" else "effective"}-model")
    val mapping = generated.resolve("resources/META-INF/viaduct-persistence.hbm.xml")
    val configuration = HibernateMetadataConfiguration(
        mappingFile = mapping,
        classpath = System.getProperty("java.class.path").split(File.pathSeparator).map(::File),
        managedEntityNames = HibernateMetadataConfiguration.managedEntityNamesIn(mapping),
        implicitNamingStrategyClassName = ViaductImplicitNamingStrategy::class.java.name,
        physicalNamingStrategyClassName = if (custom) "com.example.PrefixedPhysicalNamingStrategy" else ViaductPhysicalNamingStrategy::class.java.name,
        metadataCustomizerClassNames = if (custom) listOf("com.example.NoOpHibernateMetadataCustomizer") else emptyList(),
        dialectClassName = HibernateMetadataConfiguration.DEFAULT_DIALECT,
        hibernateSettings = HibernateMetadataConfiguration.defaultSettings(),
    )
    HibernateMetadataBootstrap.build(configuration).use { handle ->
        val effective = EffectiveHibernateModelBuilder.build(handle.metadata, model)
        PostgresqlOverlay.write(effective, output)
        PgGraphqlOverlay.write(effective, output)
        output.resolve("META-INF/pg-graphql.sql").writeText(
            PostgresqlOverlay.renderPrerequisites(effective) + PostgresqlOverlay.renderMigration(effective) +
                PostgresqlOverlay.renderRepeatable(effective) + PgGraphqlOverlay.render(effective)
        )
    }
}
