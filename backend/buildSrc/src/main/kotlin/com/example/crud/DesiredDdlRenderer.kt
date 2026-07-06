package com.example.crud

/**
 * Renders [DesiredTable]s into `CREATE TABLE` DDL that jOOQ's parser can interpret into a Meta.
 *
 * Simplification for the spike: a column literally named "id" is always treated as the primary
 * key (matches every real table in this schema). Composite/alternate primary keys are out of
 * scope until the directive contract grows a @primaryKey directive.
 *
 * Verified against jOOQ 3.19.18's DDL interpreter: unlike real Postgres, it does NOT infer
 * NOT NULL from PRIMARY KEY — `id uuid primary key` alone is interpreted as nullable. NOT NULL
 * must be written explicitly for primary-key columns or every diff falsely reports
 * `alter table ... alter id set not null`.
 *
 * Also verified: the interpreter processes CREATE TABLE statements strictly in source order and
 * throws `TableImpl does not exist` if a table's foreign key references a table not yet declared
 * earlier in the same DDL string — real Postgres allows forward FK references within a
 * transaction/session, jOOQ's interpreter does not. Tables referenced by @fk must therefore be
 * topologically sorted before referencing tables in the rendered output.
 */
object DesiredDdlRenderer {
    fun render(tables: List<DesiredTable>): String =
        topologicallySorted(tables).joinToString("\n\n") { render(it) }

    /** Orders tables so any table referenced via @fk is rendered before the table that references it. */
    private fun topologicallySorted(tables: List<DesiredTable>): List<DesiredTable> {
        val byName = tables.associateBy { it.tableName }
        val visited = mutableSetOf<String>()
        val ordered = mutableListOf<DesiredTable>()

        fun visit(table: DesiredTable, path: Set<String>) {
            if (table.tableName in visited) return
            check(table.tableName !in path) {
                "Circular @fk reference detected involving table '${table.tableName}'"
            }
            for (col in table.columns) {
                val referenced = col.references?.let { byName[it] } ?: continue
                visit(referenced, path + table.tableName)
            }
            visited += table.tableName
            ordered += table
        }

        for (table in tables) visit(table, emptySet())
        return ordered
    }

    private fun render(table: DesiredTable): String {
        val columnLines = table.columns.map { col ->
            val isPrimaryKey = col.name == "id"
            buildString {
                append("    ")
                append(col.name)
                append(" ")
                append(col.dbType)
                if (isPrimaryKey) append(" primary key")
                if (!col.nullable || isPrimaryKey) append(" not null")
                if (col.default != null) append(" default ${col.default}")
                if (col.references != null) append(" references ${col.references}")
            }
        }
        return "create table ${table.tableName} (\n" + columnLines.joinToString(",\n") + "\n);"
    }
}
