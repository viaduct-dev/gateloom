package com.example.plugins

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AuthenticationPluginTest : FunSpec({
    val objectMapper = jacksonObjectMapper()

    test("accepts a standard introspection operation") {
        val body = """
            {
              "operationName": "IntrospectionQuery",
              "query": "query IntrospectionQuery { __schema { queryType { name } } }"
            }
        """.trimIndent()

        isIntrospectionOperation(body, objectMapper) shouldBe true
    }

    test("rejects introspection mixed with application fields") {
        val body = """
            {
              "query": "{ __schema { queryType { name } } groups { id } }"
            }
        """.trimIndent()

        isIntrospectionOperation(body, objectMapper) shouldBe false
    }

    test("rejects an application query containing typename") {
        val body = """
            {
              "query": "{ __typename groups { id } }"
            }
        """.trimIndent()

        isIntrospectionOperation(body, objectMapper) shouldBe false
    }

    test("validates the selected operation in a multi-operation document") {
        val body = """
            {
              "operationName": "Groups",
              "query": "query Schema { __schema { queryType { name } } } query Groups { groups { id } }"
            }
        """.trimIndent()

        isIntrospectionOperation(body, objectMapper) shouldBe false
    }
})
