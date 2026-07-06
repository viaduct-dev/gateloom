package com.example

import com.example.crud.DesiredColumn
import com.example.crud.DesiredSchemaParser
import com.example.crud.DesiredTable
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/**
 * Golden test for the schema-diff spike's desired-state parsing (DesiredSchemaParser). A change
 * to its directive-parsing logic can't silently change the desired-state model fed into
 * SchemaDiffTask without one of these failing.
 */
class DesiredSchemaParserTest : FunSpec({

    test("type without @table is not a desired table") {
        val schema = """
            type Widget {
                id: ID!
                name: String!
            }
        """.trimIndent()

        DesiredSchemaParser().parse(schema) shouldBe emptyList()
    }

    test("@table with default table name and default column types") {
        val schema = """
            directive @table(name: String) on OBJECT
            directive @column(name: String, dbType: String, default: String) on FIELD_DEFINITION
            directive @fk(column: String, references: String!) on FIELD_DEFINITION

            type Widget @table {
                id: ID!
                name: String!
                color: String
            }
        """.trimIndent()

        DesiredSchemaParser().parse(schema) shouldBe listOf(
            DesiredTable(
                typeName = "Widget",
                tableName = "widgets",
                columns = listOf(
                    DesiredColumn(name = "id", dbType = "uuid", nullable = false, default = null, references = null),
                    DesiredColumn(name = "name", dbType = "text", nullable = false, default = null, references = null),
                    DesiredColumn(name = "color", dbType = "text", nullable = true, default = null, references = null),
                ),
            )
        )
    }

    test("@table(name) and @column overrides win over defaults") {
        val schema = """
            directive @table(name: String) on OBJECT
            directive @column(name: String, dbType: String, default: String) on FIELD_DEFINITION
            directive @fk(column: String, references: String!) on FIELD_DEFINITION

            type Widget @table(name: "widget_rows") {
                id: ID!
                createdAt: String! @column(name: "created_at", dbType: "timestamptz", default: "now()")
            }
        """.trimIndent()

        val table = DesiredSchemaParser().parse(schema).single()
        table.tableName shouldBe "widget_rows"
        val createdAt = table.columns.single { it.name == "created_at" }
        createdAt.dbType shouldBe "timestamptz"
        createdAt.default shouldBe "now()"
    }

    test("@fk sets references on the column") {
        val schema = """
            directive @table(name: String) on OBJECT
            directive @column(name: String, dbType: String, default: String) on FIELD_DEFINITION
            directive @fk(column: String, references: String!) on FIELD_DEFINITION

            type Widget @table {
                id: ID!
                categoryId: String @fk(references: "widget_categories")
            }
        """.trimIndent()

        val categoryId = DesiredSchemaParser().parse(schema).single().columns.single { it.name == "category_id" }
        categoryId.references shouldBe "widget_categories"
    }

    test("unmapped scalar without @column dbType fails loudly") {
        val schema = """
            directive @table(name: String) on OBJECT
            directive @column(name: String, dbType: String, default: String) on FIELD_DEFINITION

            type Widget @table {
                id: ID!
                weight: BigDecimal!
            }
        """.trimIndent()

        val ex = shouldThrow<IllegalStateException> {
            DesiredSchemaParser().parse(schema)
        }
        ex.message shouldContain "BigDecimal"
        ex.message shouldContain "Widget.weight"
    }
})
