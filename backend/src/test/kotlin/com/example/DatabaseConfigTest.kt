package com.example

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class DatabaseConfigTest : FunSpec({
    test("fresh databases are not baselined") {
        DatabaseConfig.shouldBaselineExistingSchema(
            hasFlywayHistory = false,
            hasApplicationSchema = false,
        ) shouldBe false
    }

    test("legacy databases without Flyway history are baselined") {
        DatabaseConfig.shouldBaselineExistingSchema(
            hasFlywayHistory = false,
            hasApplicationSchema = true,
        ) shouldBe true
    }

    test("databases with Flyway history are never re-baselined") {
        DatabaseConfig.shouldBaselineExistingSchema(
            hasFlywayHistory = true,
            hasApplicationSchema = true,
        ) shouldBe false
    }
})
