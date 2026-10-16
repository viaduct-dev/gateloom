package com.example.services

import com.example.schemaIdColumn
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpStatusCode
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

    test("root entities use generated IDs with the July schema") {
        val person = json.decodeFromString<PersonEntity>(
            """
            {
              "id": "1ac6ad7e-97d6-4cb3-8412-a8c4ee7e4c8b",
              "created_at": "2026-07-31T00:00:00Z"
            }
            """.trimIndent()
        )
        val externalGroup = json.decodeFromString<ExternalGroupEntity>(
            """
            {
              "id": "0b2312b7-da85-4d73-8a10-eeb2747e4356",
              "group_type": "GITHUB_TEAM",
              "tenant_name": "github",
              "external_id": "example/team",
              "name": "Example",
              "created_at": "2026-07-31T00:00:00Z"
            }
            """.trimIndent()
        )

        person.id shouldBe "1ac6ad7e-97d6-4cb3-8412-a8c4ee7e4c8b"
        externalGroup.id shouldBe "0b2312b7-da85-4d73-8a10-eeb2747e4356"
    }

    test("root entities prefer UUID columns with the August schema") {
        val person = json.decodeFromString<PersonEntity>(
            """
            {
              "id": "UGVyc29uOjFhYzZhZDdlLTk3ZDYtNGNiMy04NDEyLWE4YzRlZTdlNGM4Yg==",
              "_uuid_id": "1ac6ad7e-97d6-4cb3-8412-a8c4ee7e4c8b",
              "created_at": "2026-08-07T00:00:00Z"
            }
            """.trimIndent()
        )
        val externalGroup = json.decodeFromString<ExternalGroupEntity>(
            """
            {
              "id": "RXh0ZXJuYWxHcm91cDowYjIzMTJiNy1kYTg1LTRkNzMtOGExMC1lZWIyNzQ3ZTQzNTY=",
              "_uuid_id": "0b2312b7-da85-4d73-8a10-eeb2747e4356",
              "group_type": "GITHUB_TEAM",
              "tenant_name": "github",
              "external_id": "example/team",
              "name": "Example",
              "created_at": "2026-08-07T00:00:00Z"
            }
            """.trimIndent()
        )

        person.id shouldBe "1ac6ad7e-97d6-4cb3-8412-a8c4ee7e4c8b"
        externalGroup.id shouldBe "0b2312b7-da85-4d73-8a10-eeb2747e4356"
    }

    test("REST schema detection only falls back for an undefined column") {
        schemaIdColumn(HttpStatusCode.OK, null) shouldBe "_uuid_id"
        schemaIdColumn(HttpStatusCode.BadRequest, "42703") shouldBe "id"
        schemaIdColumn(HttpStatusCode.BadRequest, "42501") shouldBe null
        schemaIdColumn(HttpStatusCode.Unauthorized, null) shouldBe null
    }
})
