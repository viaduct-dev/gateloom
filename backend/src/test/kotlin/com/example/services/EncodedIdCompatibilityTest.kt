package com.example.services

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

class EncodedIdCompatibilityTest : FunSpec({
    val json = Json { ignoreUnknownKeys = true }

    test("group REST payload uses the UUID column as the application ID") {
        val group = json.decodeFromString<CheckboxGroupEntity>(
            """
            {
              "id": "R3JvdXA6MzY3ZGIyYjUtN2JlYi00OTUxLWJlMGQtYjYwZWY4NGQ3MmJl",
              "_uuid_id": "367db2b5-7beb-4951-be0d-b60ef84d72be",
              "name": "Example",
              "description": null,
              "created_by": "6f3ca645-fc67-4f42-a888-a23fa4f8d87d",
              "status": "ACTIVE",
              "created_at": "2026-07-31T00:00:00Z",
              "updated_at": "2026-07-31T00:00:00Z"
            }
            """.trimIndent()
        )

        group.id shouldBe "367db2b5-7beb-4951-be0d-b60ef84d72be"
    }

    test("external access REST payload uses the UUID column as the application ID") {
        val access = json.decodeFromString<ExternalGroupAccessEntity>(
            """
            {
              "id": "RXh0ZXJuYWxHcm91cEFjY2VzczphYWFhYWFhYS1hYWFhLWFhYWEtYWFhYS1hYWFhYWFhYWFhYWFh",
              "_uuid_id": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
              "policy_type": "GITHUB_TEAM",
              "group_id": "367db2b5-7beb-4951-be0d-b60ef84d72be",
              "external_group_id": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
              "permission": "MEMBER",
              "sync_status": "PENDING",
              "created_at": "2026-07-31T00:00:00Z"
            }
            """.trimIndent()
        )

        access.id shouldBe "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    }
})
