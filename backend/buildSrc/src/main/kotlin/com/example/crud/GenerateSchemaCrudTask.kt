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

    class KoinModuleModel(val packageName: String, resolverClassNames: List<String>) {
        val resolverClassNames: List<String> = resolverClassNames
    }

    class JooqMetadataModel(val packageName: String, parsedSchema: ParsedSchema) {
        private val types = parsedSchema.types
        val tablesType = "Map<String, Table<*>>"
        val columnsType = "Map<String, Field<Any>>"
        val postGraphileFieldNamesType = "Map<String, String>"
        val postGraphileFieldsType = "Set<String>"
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

        class TableEntry(val typeName: String, val tableName: String)
        class ColumnEntry(val key: String, val tableName: String, val colName: String)
        class PostGraphileEntry(val key: String, val postGraphileName: String)
    }
}
