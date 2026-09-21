package com.example

import dev.viaduct.persistence.hibernate.HibernateMetadataBootstrap
import dev.viaduct.persistence.hibernate.HibernateMetadataConfiguration
import dev.viaduct.persistence.hibernate.HibernateMetadataCustomizer
import dev.viaduct.persistence.hibernate.ViaductPhysicalNamingStrategy
import dev.viaduct.persistence.hibernate.ViaductImplicitNamingStrategy
import dev.viaduct.persistence.liquibase.ViaductHibernateDatabase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import liquibase.database.DatabaseFactory
import liquibase.ext.hibernate.database.HibernateDatabase
import liquibase.resource.ClassLoaderResourceAccessor
import org.hibernate.boot.MetadataBuilder
import org.hibernate.boot.Metadata
import org.hibernate.boot.model.naming.Identifier
import org.hibernate.engine.jdbc.env.spi.JdbcEnvironment
import org.hibernate.mapping.Bag
import org.hibernate.mapping.ManyToOne

/** Checks Gateloom's generated model; generic mapping behavior is tested by pg-persistence. */
class HibernateSchemaModelTest : FunSpec({
    val mappingFile = File(
        "build/generated/schema-generation-test-model/resources/META-INF/viaduct-persistence.hbm.xml",
    )

    test("generates only Gateloom database entities, excluding external provider nodes") {
        HibernateMetadataConfiguration.managedEntityNamesIn(mappingFile).toSet() shouldBe setOf(
            "AccessRequest", "DiscordServerRoleGroup", "ExternalGroup", "ExternalGroupAccess",
            "ExternalIdentity", "Group", "GroupMember", "ImportRequest", "OnboardingRequest",
            "Person", "SyncJob", "TenantAsset", "TenantAssetPolicy",
        )
    }

    test("preserves Gateloom database relationships including paginated resolver fields") {
        HibernateMetadataBootstrap.build(metadataConfigurationFor(mappingFile)).use { bootstrap ->
            val group = bootstrap.metadata.getEntityBinding("Group")
            group.getProperty("members").value.shouldBeInstanceOf<Bag>().collectionTable.name shouldBe "group_members"
            group.getProperty("externalAccesses").value.shouldBeInstanceOf<Bag>().collectionTable.name shouldBe "external_group_accesses"
            val membership = bootstrap.metadata.getEntityBinding("GroupMember")
            membership.getProperty("person").value.shouldBeInstanceOf<ManyToOne>().referencedEntityName shouldBe "Person"
        }
    }

    test("loads consumer naming strategies and metadata customizers after compilation") {
        val overlay = java.io.File(
            "build/generated/schema-generation-test-customized-model/" +
                "META-INF/pg-graphql-overlay.sql"
        ).readText()

        overlay shouldContain "COMMENT ON TABLE \"public\".\"custom_groups\""
        overlay shouldContain "custom_group_members"
    }

    test("Liquibase uses the exact shared Hibernate metadata bootstrap") {
        val configuration = customizedMetadataConfiguration()
        val directTables = HibernateMetadataBootstrap.build(configuration).use {
            metadataTableNames(it.metadata)
        }

        val resourceAccessor = ClassLoaderResourceAccessor(javaClass.classLoader)
        ViaductHibernateDatabase.reference(configuration).use { reference ->
            val database = DatabaseFactory.getInstance().openDatabase(
                reference.url,
                null,
                null,
                null,
                resourceAccessor,
            )
            try {
                database.shortName shouldBe "hibernateViaduct"
                metadataTableNames((database as HibernateDatabase).metadata) shouldBe directTables
            } finally {
                database.close()
                resourceAccessor.close()
            }
        }
    }

})

private fun customizedMetadataConfiguration(): HibernateMetadataConfiguration =
    metadataConfigurationFor(
        mappingFile =
            File(
                "build/generated/schema-generation-test-model/resources/META-INF/viaduct-persistence.hbm.xml",
            ),
        physicalNamingStrategyClassName = PrefixedPhysicalNamingStrategy::class.java.name,
        metadataCustomizerClassNames = listOf(NoOpHibernateMetadataCustomizer::class.java.name),
    )

private fun metadataConfigurationFor(
    mappingFile: File,
    physicalNamingStrategyClassName: String = ViaductPhysicalNamingStrategy::class.java.name,
    metadataCustomizerClassNames: List<String> = emptyList(),
): HibernateMetadataConfiguration {
    val classpath =
        (
            System.getProperty("java.class.path")
                .split(File.pathSeparator)
                .map(::File) +
                listOf(
                    File("build/classes/kotlin/main"),
                    File("build/classes/kotlin/test"),
                )
        ).filter(File::exists).distinct()
    return HibernateMetadataConfiguration(
        mappingFile = mappingFile,
        classpath = classpath,
        managedEntityNames = HibernateMetadataConfiguration.managedEntityNamesIn(mappingFile),
        implicitNamingStrategyClassName = ViaductImplicitNamingStrategy::class.java.name,
        physicalNamingStrategyClassName = physicalNamingStrategyClassName,
        metadataCustomizerClassNames = metadataCustomizerClassNames,
        dialectClassName = HibernateMetadataConfiguration.DEFAULT_DIALECT,
        hibernateSettings = HibernateMetadataConfiguration.defaultSettings(),
    )
}

private fun metadataTableNames(metadata: Metadata): Set<String> =
    metadata.collectTableMappings()
        .filter { it.isPhysicalTable }
        .map { it.name }
        .toSet()

class PrefixedPhysicalNamingStrategy : ViaductPhysicalNamingStrategy() {
    override fun toPhysicalTableName(
        logicalName: Identifier,
        jdbcEnvironment: JdbcEnvironment,
    ): Identifier {
        val defaultName = super.toPhysicalTableName(logicalName, jdbcEnvironment)
        return Identifier.toIdentifier("custom_${defaultName.text}", defaultName.isQuoted)
    }
}

class NoOpHibernateMetadataCustomizer : HibernateMetadataCustomizer {
    override fun customize(metadataBuilder: MetadataBuilder) = Unit
}
