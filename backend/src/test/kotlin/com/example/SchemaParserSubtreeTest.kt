package com.example

import com.example.crud.SchemaParser
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class SchemaParserSubtreeTest : FunSpec({

    test("@subtree types are collected in subtreeTypes") {
        val schema = """
            directive @subtree on OBJECT
            directive @scope(to: [String!]!) repeatable on OBJECT | INPUT_OBJECT | ENUM | INTERFACE | UNION
            type Widget implements Node @scope(to: ["default"]) @subtree {
                id: ID!
                name: String!
            }
            type Gadget implements Node @scope(to: ["default"]) {
                id: ID!
                label: String!
            }
            interface Node { id: ID! }
        """.trimIndent()

        val result = SchemaParser().parse(schema)

        result.subtreeTypes shouldBe setOf("Widget")
    }

    test("@subtree type with @resolver field fails at parse time") {
        val schema = """
            directive @subtree on OBJECT
            directive @resolver(isSelective: Boolean! = false) on FIELD_DEFINITION | OBJECT
            directive @scope(to: [String!]!) repeatable on OBJECT | INPUT_OBJECT | ENUM | INTERFACE | UNION
            type Widget implements Node @scope(to: ["default"]) @subtree {
                id: ID!
                name: String!
                computed: String! @resolver
            }
            interface Node { id: ID! }
        """.trimIndent()

        val ex = shouldThrow<IllegalStateException> {
            SchemaParser().parse(schema)
        }
        ex.message shouldContain "Widget"
        ex.message shouldContain "computed"
        ex.message shouldContain "@resolver"
    }

    test("@subtree type with no @resolver fields parses successfully") {
        val schema = """
            directive @subtree on OBJECT
            directive @resolver(isSelective: Boolean! = false) on FIELD_DEFINITION | OBJECT
            directive @scope(to: [String!]!) repeatable on OBJECT | INPUT_OBJECT | ENUM | INTERFACE | UNION
            type Widget implements Node @scope(to: ["default"]) @subtree {
                id: ID!
                name: String!
            }
            interface Node { id: ID! }
        """.trimIndent()

        val result = SchemaParser().parse(schema)

        result.subtreeTypes shouldBe setOf("Widget")
    }
})
