package com.example.crud

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import java.io.File

private val koinModuleTemplate = stTemplate(
    """
    package <mdl.packageName>

    import org.koin.core.module.dsl.singleOf
    import org.koin.dsl.module

    val generatedCrudModule = module {
        <mdl.resolverClassNames: { name | singleOf(::<name>)}; separator="\n">
    }
    """
)

private val jooqMetadataTemplate = stTemplate(
    """
    package <mdl.packageName>

    import org.jooq.Field
    import org.jooq.Table
    import org.jooq.impl.DSL

    object GeneratedJooqMetadata {

        private val tables: <mdl.tablesType> = mapOf(
            <mdl.tableEntries: { e | "<e.typeName>" to DSL.table(DSL.name("<e.tableName>"))}; separator=",\n">
        )

        private val columns: <mdl.columnsType> = mapOf(
            <mdl.columnEntries: { e | "<e.key>" to DSL.field(DSL.name("<e.tableName>", "<e.colName>"))}; separator=",\n">
        )

        private val postGraphileFieldNames: <mdl.postGraphileFieldNamesType> = mapOf(
            <mdl.postGraphileEntries: { e | "<e.key>" to "<e.postGraphileName>"}; separator=",\n">
        )

        private val postGraphileFields: <mdl.postGraphileFieldsType> = setOf(
            <mdl.postGraphileEntries: { e | "<e.key>"}; separator=",\n">
        )

        val subtreeTypes: <mdl.subtreeTypesType> = setOf(
            <mdl.subtreeTypeEntries: { name | "<name>"}; separator=",\n">
        )

        fun getTable(typeName: String): <mdl.tableReturnType> =
            tables[typeName] ?: error("No table mapping for type '${"$"}{typeName}'")

        @Suppress("UNCHECKED_CAST")
        fun getColumn(typeName: String, fieldName: String): <mdl.columnReturnType> =
            columns["${"$"}{typeName}.${"$"}{fieldName}"]
                ?: error("No column mapping for '${"$"}{typeName}.${"$"}{fieldName}'")

        fun isPostGraphileField(typeName: String, fieldName: String): Boolean =
            "${"$"}{typeName}.${"$"}{fieldName}" in postGraphileFields

        fun getPostGraphileFieldName(typeName: String, fieldName: String): String =
            postGraphileFieldNames["${"$"}{typeName}.${"$"}{fieldName}"] ?: fieldName

        fun isSubtreeType(typeName: String): Boolean = typeName in subtreeTypes
    }
    """
)

abstract class GenerateSchemaCrudTask : DefaultTask() {

    @get:InputDirectory
    abstract val schemaDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Input
    abstract val basePackage: Property<String>

    /** Directory where Flyway migration SQL files live. If set, a smart-comment migration is emitted. */
    @get:Optional
    @get:Input
    abstract val migrationsDir: Property<String>

    @TaskAction
    fun generate() {
        // Wipe the output dir first so stale files from removed schema types don't persist.
        outputDir.get().asFile.deleteRecursively()

        val schemaFiles = schemaDir.get().asFile
            .walkTopDown()
            .filter { it.isFile && it.extension == "graphqls" }
            .sortedBy { it.name }
            .toList()
        if (schemaFiles.isEmpty()) {
            logger.warn("generateSchemaCrud: no .graphqls files found in ${schemaDir.get().asFile}")
            return
        }
        val schema = schemaFiles.joinToString("\n\n") { it.readText() }
        val pkg = basePackage.get()
        val outRoot = outputDir.get().asFile

        val parsed = SchemaParser().parse(schema)

        if (parsed.types.isEmpty() && parsed.operations.isEmpty()) {
            logger.warn("generateSchemaCrud: no CRUD types or operations found in schema")
            return
        }

        val dboGen = DboGenerator(pkg)
        for (type in parsed.types) {
            dboGen.generate(type).write(outFile(outRoot, pkg, "${type.name}Dbo"))
            logger.lifecycle("  wrote ${type.name}Dbo.kt")
        }

        val resolverGen = ResolverGenerator(pkg, parsed.types)
        for (op in parsed.operations) {
            val className = "${op.fieldName.replaceFirstChar { it.uppercaseChar() }}CrudResolver"
            resolverGen.generate(op).write(outFile(outRoot, pkg, className))
            logger.lifecycle("  wrote $className.kt")
        }

        val fieldGen = FieldResolverGenerator(pkg, parsed.types)
        for (fr in parsed.fieldResolvers) {
            val className = "${fr.parentType}${fr.fieldName.replaceFirstChar { it.uppercaseChar() }}CrudResolver"
            fieldGen.generate(fr).write(outFile(outRoot, pkg, className))
            logger.lifecycle("  wrote $className.kt")
        }

        STContents(jooqMetadataTemplate, JooqMetadataModel(pkg, parsed))
            .write(outFile(outRoot, pkg, "GeneratedJooqMetadata"))
        logger.lifecycle("  wrote GeneratedJooqMetadata.kt")

        val allResolverNames = buildList {
            for (op in parsed.operations)
                add("Default${op.fieldName.replaceFirstChar { it.uppercaseChar() }}CrudResolver")
            for (fr in parsed.fieldResolvers)
                add("Default${fr.parentType}${fr.fieldName.replaceFirstChar { it.uppercaseChar() }}CrudResolver")
        }
        STContents(koinModuleTemplate, KoinModuleModel(pkg, allResolverNames))
            .write(outFile(outRoot, pkg, "GeneratedKoinModule"))
        logger.lifecycle("  wrote GeneratedKoinModule.kt")

        if (migrationsDir.isPresent) {
            val migDir = File(migrationsDir.get())
            val migrationSql = generatePostGraphileSmartCommentMigration(parsed)
            if (migrationSql != null) {
                // V20260702000000__postgraphile_smart_comments.sql already ran in production
                // with PostGraphile-specific @fieldName/@foreignFieldName comments — those are
                // meaningless to pg_graphql and that migration can no longer be edited (Flyway
                // checksums already-applied files). pg_graphql schema-alignment comments live in
                // this separate, later migration instead. Like the old file, this is only
                // written once: once it has run against any database (including production),
                // Flyway will reject further edits to it — a future schema change that needs a
                // different set of renames must add a NEW migration file, not edit this one.
                val migFile = File(migDir, "V20260707000000__enable_pg_graphql.sql")
                if (!migFile.exists()) {
                    migDir.mkdirs()
                    migFile.writeText(migrationSql)
                    logger.lifecycle("  wrote ${migFile.name}")
                }
            }
        }

        logger.lifecycle(
            "generateSchemaCrud: generated ${parsed.types.size} DBO(s), " +
            "${parsed.operations.size} resolver(s), " +
            "${parsed.fieldResolvers.size} field resolver(s), " +
            "and GeneratedJooqMetadata + GeneratedKoinModule"
        )
    }

    private fun outFile(outRoot: File, pkg: String, className: String): File {
        val dir = File(outRoot, pkg.replace('.', '/'))
        dir.mkdirs()
        return File(dir, "$className.kt")
    }

    /**
     * Generate a Flyway migration SQL file that configures pg_graphql's auto-generated schema
     * to match the Viaduct schema: one `@graphql({"name": ...})` table-level rename per
     * @subtree type (so pg_graphql's Connection/Edge/Node type names line up with our GRT type
     * names), plus FK-constraint renames wherever a relation field name differs from
     * pg_graphql's default (`<fkCol minus _id>` for forward relations, `<childTable>Collection`
     * for reverse relations — see [SchemaParser.postGraphileFields]).
     *
     * Only emits comments for table-backed types (payload types have no real FK constraints).
     * Returns null if there are no applicable renames.
     */
    private fun generatePostGraphileSmartCommentMigration(parsed: ParsedSchema): String? {
        val tableTypeNames = parsed.types.map { it.name }.toSet()
        val tableNameByType = parsed.types.associate { it.name to it.tableName }

        val lines = mutableListOf<String>()
        lines += "-- Enable Supabase's built-in pg_graphql extension and configure it to match the"
        lines += "-- Viaduct field-naming conventions that @subtree-owned types rely on. pg_graphql"
        lines += "-- is disabled by default in Supabase's own init scripts; creating the extension"
        lines += "-- re-triggers Supabase's event trigger that wires up graphql_public.graphql() and"
        lines += "-- grants execute on graphql.resolve to anon/authenticated/service_role."
        lines += "-- Generated by GenerateSchemaCrudTask — do not edit by hand."
        lines += "CREATE EXTENSION IF NOT EXISTS pg_graphql;"
        lines += ""
        lines += "-- inflect_names converts snake_case columns/tables to camelCase/PascalCase,"
        lines += "-- matching the field names Viaduct's forwarded fragments request."
        lines += "COMMENT ON SCHEMA public IS E'@graphql({\"inflect_names\": true})';"
        lines += ""

        // Table-level renames: only @subtree types need pg_graphql's Connection/Edge/Node type
        // names to match our GRT names, since only those are queried directly through pg_graphql.
        for (typeName in parsed.subtreeTypes.sorted()) {
            val tableName = tableNameByType[typeName] ?: continue
            lines += "COMMENT ON TABLE public.$tableName IS E'@graphql({\"name\": \"$typeName\"})';"
        }
        lines += ""

        // Collect FK-constraint renames: constraintKey → map of directive key → fieldName
        data class ConstraintComment(val childTable: String, val constraintName: String, val directiveKey: String, val viaductName: String)
        val comments = mutableListOf<ConstraintComment>()

        for (pgField in parsed.postGraphileFields) {
            if (pgField.fieldName == pgField.postGraphileName) continue
            // Only process fields on table-backed types
            if (pgField.typeName !in tableTypeNames) continue

            val parentType = pgField.typeName
            val viaductName = pgField.fieldName
            val pgName = pgField.postGraphileName

            val isForwardRelation = pgName == viaductName
            if (isForwardRelation) {
                // e.g. GroupMember.person: FK constraint lives on group_members, col person_id
                val childTable = tableNameByType[parentType] ?: continue
                val fkCol = "${toSnakeCase(viaductName)}_id"
                comments += ConstraintComment(childTable, "${childTable}_${fkCol}_fkey", "foreign_name", viaductName)
            } else {
                // Reverse relation: e.g. Group.members -> default groupMembersCollection.
                // The FK constraint lives on the CHILD table, which the Collection type's
                // element type tells us (already resolved into unwrapped.name upstream); derive
                // it back from the default name's "...Collection" suffix.
                if (!pgName.endsWith("Collection")) continue
                val childTableCamel = pgName.removeSuffix("Collection")
                val childTable = toSnakeCase(childTableCamel)
                val fkCol = "${toSnakeCase(parentType)}_id"
                comments += ConstraintComment(childTable, "${childTable}_${fkCol}_fkey", "local_name", viaductName)
            }
        }

        if (comments.isEmpty() && parsed.subtreeTypes.isEmpty()) return null

        // Group by constraint so we can emit one COMMENT per constraint (combining directives)
        val grouped = comments.groupBy { "${it.childTable}/${it.constraintName}" }

        for ((_, entries) in grouped) {
            val first = entries.first()
            val directiveJson = entries.joinToString(", ") { "\"${it.directiveKey}\": \"${it.viaductName}\"" }
            lines += "COMMENT ON CONSTRAINT ${first.constraintName} ON public.${first.childTable}"
            lines += "    IS E'@graphql({$directiveJson})';"
            lines += ""
        }

        return lines.joinToString("\n")
    }

    private fun toPascalCase(snakeCase: String): String =
        snakeCase.split("_").joinToString("") { it.replaceFirstChar { c -> c.uppercaseChar() } }

    class KoinModuleModel(val packageName: String, resolverClassNames: List<String>) {
        val resolverClassNames: List<String> = resolverClassNames
    }

    class JooqMetadataModel(val packageName: String, parsedSchema: ParsedSchema) {
        private val types = parsedSchema.types
        val tablesType = "Map<String, Table<*>>"
        val columnsType = "Map<String, Field<Any>>"
        val postGraphileFieldNamesType = "Map<String, String>"
        val postGraphileFieldsType = "Set<String>"
        val subtreeTypesType = "Set<String>"
        val tableReturnType = "Table<*>"
        val columnReturnType = "Field<Any>"
        val tableEntries: List<TableEntry> = types.map {
            TableEntry(it.name, it.tableName)
        }
        val columnEntries: List<ColumnEntry> = types.flatMap { t ->
            t.fields.map { f ->
                ColumnEntry(
                    key = "${t.name}.${f.name}",
                    tableName = t.tableName,
                    colName = toSnakeCase(f.name),
                )
            }
        }
        val postGraphileEntries: List<PostGraphileEntry> = parsedSchema.postGraphileFields.map {
            PostGraphileEntry(
                key = "${it.typeName}.${it.fieldName}",
                postGraphileName = it.postGraphileName,
            )
        }
        val subtreeTypeEntries: List<String> = parsedSchema.subtreeTypes.sorted()

        class TableEntry(val typeName: String, val tableName: String)
        class ColumnEntry(val key: String, val tableName: String, val colName: String)
        class PostGraphileEntry(val key: String, val postGraphileName: String)
    }
}
