package com.example.crud

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.*
import org.jooq.SQLDialect
import org.jooq.impl.DSL

/**
 * Spike task: diffs the desired DDL for @table-annotated schema types against a scoped set of
 * "before" migration files, using jOOQ's interpreted Meta.migrateTo() — no live database
 * connection on either side (see DSLContext.meta(String...) / Meta.migrateTo(Meta)).
 *
 * Deliberately scoped, per the schema-diff spike design doc:
 *  - Only @table-annotated types are considered "desired state" — never SchemaParser's structural
 *    id: ID! inference, which already misclassifies non-table view/API shapes in this schema
 *    (e.g. TenantAssetSummary, AdminAssetView).
 *  - beforeMigrationFiles is explicit and narrow (the toy table's own migration history), not the
 *    full schema/migrations/core/ directory — most of that directory's files contain
 *    RLS/PL-pgSQL/DO-block statements not guaranteed to parse.
 *  - Output is written under build/, for human review only. This task never writes into
 *    schema/migrations/core/ and never auto-applies anything.
 *  - migrateTo() cannot detect renames (they surface as drop+add); this task does not attempt to
 *    detect or suppress that. Output must always be reviewed by a person before becoming a real
 *    migration.
 */
abstract class SchemaDiffTask : DefaultTask() {

    @get:InputDirectory
    abstract val schemaDir: DirectoryProperty

    /** Migration files representing the "before" state. Scoped narrowly — see class doc. */
    @get:InputFiles
    abstract val beforeMigrationFiles: ConfigurableFileCollection

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    @TaskAction
    fun diff() {
        val schemaFiles = schemaDir.get().asFile
            .walkTopDown()
            .filter { it.isFile && it.extension == "graphqls" }
            .sortedBy { it.name }
            .toList()
        val schema = schemaFiles.joinToString("\n\n") { it.readText() }

        val desiredTables = DesiredSchemaParser().parse(schema)
        if (desiredTables.isEmpty()) {
            logger.warn("schemaDiff: no @table-annotated types found — nothing to diff")
            outputFile.get().asFile.also { it.parentFile.mkdirs() }.writeText(
                "-- schemaDiff: no @table-annotated types found in schema; nothing to compare.\n"
            )
            return
        }

        val beforeDdl = beforeMigrationFiles.files
            .sortedBy { it.name }
            .joinToString("\n\n") { it.readText() }

        val afterDdl = DesiredDdlRenderer.render(desiredTables)

        val ctx = DSL.using(SQLDialect.POSTGRES)
        val metaBefore = ctx.meta(beforeDdl)
        val metaAfter = ctx.meta(afterDdl)

        val queries = metaBefore.migrateTo(metaAfter)
        val statements = queries.map { it.toString() + ";" }

        val out = outputFile.get().asFile
        out.parentFile.mkdirs()
        if (statements.isEmpty()) {
            out.writeText("-- schemaDiff: no differences between before and desired state.\n")
            logger.lifecycle("schemaDiff: no differences found")
        } else {
            out.writeText(
                "-- schemaDiff: REVIEW ONLY. Not applied, not a Flyway migration.\n" +
                "-- Renames are NOT detected by this diff — a renamed column/table will appear\n" +
                "-- here as drop+add. Confirm with a human before turning this into a real migration.\n\n" +
                statements.joinToString("\n")
            )
            logger.lifecycle("schemaDiff: wrote ${statements.size} statement(s) to ${out.absolutePath}")
        }
    }
}
