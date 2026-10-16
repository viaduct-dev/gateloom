package com.example.sync

import com.pulumi.test.Mocks
import com.pulumi.test.PulumiTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture

/** Exercise the real Pulumi SDK serializer/invoke decoder without Google credentials or a CLI. */
class GoogleWorkspacePulumiTest {
    @Test
    fun `provider lookups and membership resources use the expected bridge schema`() {
        val calls = mutableListOf<String>()
        val resources = mutableListOf<Mocks.ResourceArgs>()
        val mocks = object : Mocks {
            override fun newResourceAsync(args: Mocks.ResourceArgs): CompletableFuture<Mocks.ResourceResult> {
                resources += args
                return CompletableFuture.completedFuture(Mocks.ResourceResult.of(java.util.Optional.of(requireNotNull(args.name)), requireNotNull(args.inputs)))
            }

            override fun callAsync(args: Mocks.CallArgs): CompletableFuture<Map<String, Any>> {
                calls += requireNotNull(args.token)
                return CompletableFuture.completedFuture(when (args.token) {
                    "googleworkspace:index/getGroup:getGroup" -> mapOf("id" to "group-id", "email" to "engineering@example.com", "name" to "Engineering", "adminCreated" to true)
                    "googleworkspace:index/getGroupMembers:getGroupMembers" -> mapOf("members" to listOf(
                        mapOf("id" to "user-id", "email" to "owner@example.com", "role" to "OWNER", "type" to "USER")))
                    else -> error("Unexpected provider lookup: ${args.token}")
                })
            }
        }
        try {
            PulumiTest.withMocks(mocks).runTest { ctx ->
                val ref = CompletableFuture.completedFuture("mock-package")
                val provider = GoogleWorkspacePulumi.Provider(GoogleWorkspacePulumi.ProviderArgs("{}", "C123", "admin@example.com"), ref)
                val group = GoogleWorkspacePulumi.getGroup("engineering@example.com", provider, ref).join()
                assertEquals("group-id", group.id())
                val members = GoogleWorkspacePulumi.getMembers(group.id(), provider, ref).join().members()
                assertEquals("OWNER", members.single().role())
                GoogleWorkspacePulumi.Member("member-alice", group.id(), "alice@example.com", provider, ref)
                ctx.export("groupId", group.id())
            }.throwOnError()
            val member = resources.single { it.type == "googleworkspace:index/groupMember:GroupMember" }
            assertEquals("MEMBER", requireNotNull(member.inputs)["role"])
            assertEquals("group-id", requireNotNull(member.inputs)["groupId"])
            assertEquals("alice@example.com", requireNotNull(member.inputs)["email"])
            assertTrue(calls.contains("googleworkspace:index/getGroupMembers:getGroupMembers"))
            assertTrue(resources.none { it.type?.endsWith(":Group") == true || it.type?.endsWith(":User") == true })
        } finally {
            PulumiTest.cleanup()
        }
    }
}
