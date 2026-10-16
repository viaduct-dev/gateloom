package com.example.sync

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class GoogleGroupSyncTest : FunSpec({
    test("overlapping mappings keep a member until the final mapping is removed") {
        val db = FakeStackDb().apply {
            policy("asset", "engineering", "MEMBER")
            policy("asset", "staff", "MEMBER")
            member("engineering", "alice")
            member("staff", "alice")
            identities += FakeStackDb.FakeIdentity("alice", "google", "Alice@example.com")
        }
        resolveGoogleGroupMembers("asset", db) shouldBe setOf("alice@example.com")
        db.policies.removeAll { it.groupId == "engineering" }
        resolveGoogleGroupMembers("asset", db) shouldBe setOf("alice@example.com")
        db.policies.clear()
        resolveGoogleGroupMembers("asset", db) shouldBe emptySet()
    }

    test("missing Google identities block instead of yielding an incomplete desired set") {
        val db = FakeStackDb().apply {
            policy("asset", "group", "MEMBER")
            member("group", "unknown")
        }
        shouldThrow<IllegalArgumentException> { resolveGoogleGroupMembers("asset", db) }
        db.identities += FakeStackDb.FakeIdentity("unknown", "google", "invalid-email")
        shouldThrow<IllegalArgumentException> { resolveGoogleGroupMembers("asset", db) }
    }

    test("unmanaged members and organization roles are never adopted") {
        val live = listOf(
            GoogleGroupMember("owner@example.com", "OWNER"),
            GoogleGroupMember("manager@example.com", "MANAGER"),
            GoogleGroupMember("existing@example.com", "MEMBER"),
            GoogleGroupMember("unrelated@example.com", "MEMBER"),
        )
        val desired = setOf("owner@example.com", "manager@example.com", "existing@example.com", "new@example.com")
        val plan = planGoogleGroupMemberships(desired, emptySet(), live)
        plan.managed shouldBe setOf("new@example.com")
        plan.preserved shouldBe desired - "new@example.com"
    }

    test("owned ordinary memberships stay managed and removed mappings revoke only owned members") {
        val live = listOf(GoogleGroupMember("alice@example.com", "MEMBER"), GoogleGroupMember("owner@example.com", "OWNER"))
        planGoogleGroupMemberships(setOf("alice@example.com"), setOf("alice@example.com"), live).managed shouldBe setOf("alice@example.com")
        planGoogleGroupMemberships(emptySet(), setOf("alice@example.com"), live).managed shouldBe emptySet()
    }

    test("externally promoted memberships block both demotion and deletion") {
        listOf("OWNER", "MANAGER").forEach { role ->
            val live = listOf(GoogleGroupMember("alice@example.com", role))
            shouldThrow<IllegalArgumentException> { planGoogleGroupMemberships(setOf("alice@example.com"), setOf("alice@example.com"), live) }
            shouldThrow<IllegalArgumentException> { planGoogleGroupMemberships(emptySet(), setOf("alice@example.com"), live) }
        }
    }

    test("stable provider member IDs detect promotions after an email rename") {
        val live = listOf(GoogleGroupMember("renamed@example.com", "OWNER", memberId = "123"))
        shouldThrow<IllegalArgumentException> {
            planGoogleGroupMemberships(emptySet(), setOf("alice@example.com"), live, mapOf("alice@example.com" to "123"))
        }
    }

    test("retry after partial apply retains existing ownership and preserves other live members") {
        val live = listOf(GoogleGroupMember("alice@example.com", "MEMBER"), GoogleGroupMember("unmanaged@example.com", "MEMBER"))
        val desired = setOf("alice@example.com", "bob@example.com", "unmanaged@example.com")
        val plan = planGoogleGroupMemberships(desired, setOf("alice@example.com"), live)
        plan.managed shouldBe setOf("alice@example.com", "bob@example.com")
        plan.preserved shouldBe setOf("unmanaged@example.com")
        googleMemberResourceName("alice@example.com") shouldBe googleMemberResourceName("alice@example.com")
    }

    test("stack ownership comes only from GroupMember state for the exact target") {
        val resource = mapOf("type" to "googleworkspace:index/groupMember:GroupMember", "id" to "groups/group-id/members/123",
            "inputs" to mapOf("email" to "Alice@example.com", "groupId" to "group-id", "role" to "MEMBER"))
        val state = mapOf("resources" to listOf(mapOf("type" to "pulumi:providers:googleworkspace"), resource))
        managedGoogleMemberships(state, "group-id") shouldBe mapOf("alice@example.com" to "123")
        shouldThrow<IllegalArgumentException> { managedGoogleMemberships(state, "different-group") }
    }
})
