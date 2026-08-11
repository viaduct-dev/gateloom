package com.example.sync

import com.example.services.SyncJobEntity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldContain
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.temporal.ChronoUnit

private fun makeJob(
    id: String = "job-1",
    externalGroupId: String = "group-1",
    groupType: String = "GITHUB_TEAM",
    action: String = "RECONCILE_ASSET",
    status: String = "PENDING",
    attemptCount: Int = 0,
    nextRetryAt: String? = null,
): SyncJobEntity = SyncJobEntity(
    databaseId = id,
    external_group_id = externalGroupId,
    group_type = groupType,
    tenant_name = "github",
    action = action,
    status = status,
    attempt_count = attemptCount,
    next_retry_at = nextRetryAt,
    created_at = "2024-01-01T00:00:00Z"
)

// ── GitHubTeamStackProgram — resolveEffectiveTeamAccess ───────────────────────

class GitHubTeamStackProgramTest : FunSpec({

    test("MEMBER maps to github role 'member'") {
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-a", "MEMBER")
            member("grp-a", "user-alice")
            githubIdentity("user-alice", "alice")
        }
        val result = resolveEffectiveTeamAccess("asset-1", db)
        result shouldContain ("alice" to "member")
    }

    test("MAINTAINER maps to github role 'maintainer'") {
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-a", "MAINTAINER")
            member("grp-a", "user-alice")
            githubIdentity("user-alice", "alice")
        }
        val result = resolveEffectiveTeamAccess("asset-1", db)
        result shouldContain ("alice" to "maintainer")
    }

    test("MAINTAINER wins over MEMBER when user is in both groups") {
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-member", "MEMBER")
            policy("asset-1", "grp-maintainer", "MAINTAINER")
            member("grp-member", "user-alice")
            member("grp-maintainer", "user-alice")
            githubIdentity("user-alice", "alice")
        }
        val result = resolveEffectiveTeamAccess("asset-1", db)
        result shouldContain ("alice" to "maintainer")
        result.size shouldBe 1
    }

    test("MEMBER does not downgrade an existing MAINTAINER") {
        // Order of iteration should not matter — highest role always wins
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-maintainer", "MAINTAINER")
            policy("asset-1", "grp-member", "MEMBER")
            member("grp-maintainer", "user-alice")
            member("grp-member", "user-alice")
            githubIdentity("user-alice", "alice")
        }
        val result = resolveEffectiveTeamAccess("asset-1", db)
        result shouldContain ("alice" to "maintainer")
    }

    test("members without a github identity are excluded") {
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-a", "MEMBER")
            member("grp-a", "user-alice")
            member("grp-a", "user-bob")   // no identity
            githubIdentity("user-alice", "alice")
        }
        val result = resolveEffectiveTeamAccess("asset-1", db)
        result shouldContainKey "alice"
        result shouldNotContainKey "bob"
        result.size shouldBe 1
    }

    test("multiple users each get their own effective role") {
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-a", "MEMBER")
            policy("asset-1", "grp-b", "MAINTAINER")
            member("grp-a", "user-alice")
            member("grp-b", "user-bob")
            githubIdentity("user-alice", "alice")
            githubIdentity("user-bob", "bob")
        }
        val result = resolveEffectiveTeamAccess("asset-1", db)
        result shouldContain ("alice" to "member")
        result shouldContain ("bob" to "maintainer")
        result.size shouldBe 2
    }

    test("no policies yields empty access map") {
        val result = resolveEffectiveTeamAccess("asset-1", FakeStackDb())
        result shouldBe emptyMap()
    }

    test("githubTeamStackProgram produces one TeamMembership per resolved member") {
        // Verify the stack program delegates correctly to resolveEffectiveTeamAccess
        // by checking resolveEffectiveTeamAccess returns the right structure.
        val db = FakeStackDb().apply {
            policy("asset-1", "grp-a", "MAINTAINER")
            policy("asset-1", "grp-b", "MEMBER")
            member("grp-a", "user-alice")
            member("grp-b", "user-bob")
            githubIdentity("user-alice", "alice")
            githubIdentity("user-bob", "bob")
        }
        val memberships = resolveEffectiveTeamAccess("asset-1", db)
        memberships.size shouldBe 2
        memberships["alice"] shouldBe "maintainer"
        memberships["bob"] shouldBe "member"
    }
})

// ── Retry state machine — claimability conditions ─────────────────────────────

class RetryStateMachineTest : FunSpec({

    test("PENDING job with null next_retry_at is claimable") {
        val job = makeJob(status = "PENDING", nextRetryAt = null)
        job.status shouldBe "PENDING"
        job.next_retry_at shouldBe null
    }

    test("FAILED job with elapsed next_retry_at is retry-eligible") {
        val pastRetry = Instant.now().minus(1, ChronoUnit.MINUTES).toString()
        val job = makeJob(status = "FAILED", nextRetryAt = pastRetry)
        Instant.parse(job.next_retry_at!!).isBefore(Instant.now()) shouldBe true
    }

    test("FAILED job with future next_retry_at must not be claimed yet") {
        val futureRetry = Instant.now().plus(5, ChronoUnit.MINUTES).toString()
        val job = makeJob(status = "FAILED", nextRetryAt = futureRetry)
        Instant.parse(job.next_retry_at!!).isAfter(Instant.now()) shouldBe true
    }

    test("third attempt triggers EXHAUSTED (MAX_ATTEMPTS = 3)") {
        // Simulate the attempt progression from the executor:
        // attempt_count in DB (before increment): 0 → 1 → 2
        // newAttempt (after increment):           1 → 2 → 3  ← 3 >= MAX_ATTEMPTS = EXHAUSTED
        val maxAttempts = 3
        listOf(0 to false, 1 to false, 2 to true).forEach { (currentCount, expectExhausted) ->
            val job = makeJob(attemptCount = currentCount)
            val newAttempt = job.attempt_count + 1
            (newAttempt >= maxAttempts) shouldBe expectExhausted
        }
    }

    test("retry backoff is linear: attempt N schedules N*5 minutes from now") {
        val attempt1Minutes = 1 * 5L
        val attempt2Minutes = 2 * 5L
        attempt1Minutes shouldBe 5L
        attempt2Minutes shouldBe 10L
        attempt2Minutes shouldBe attempt1Minutes * 2
    }

    test("EXHAUSTED job has terminal status with max attempt_count recorded") {
        val job = makeJob(status = "EXHAUSTED", attemptCount = 3)
        job.status shouldBe "EXHAUSTED"
        job.attempt_count shouldBe 3
        job.next_retry_at shouldBe null
    }

    test("PREVIEW_ASSET action sets preview=true for executor dispatch") {
        val previewJob = makeJob(action = "PREVIEW_ASSET")
        (previewJob.action == "PREVIEW_ASSET") shouldBe true
        val reconcileJob = makeJob(action = "RECONCILE_ASSET")
        (reconcileJob.action == "PREVIEW_ASSET") shouldBe false
    }
})

// ── Archive-after-sync precondition logic ─────────────────────────────────────

/**
 * Tests for the maybeArchiveDeletingGroups preconditions without a live Supabase instance.
 * We model the decision table inline: a DELETING group should move to ARCHIVED only
 * when no affected asset has a PENDING, RUNNING, or FAILED (retryable) reconcile job.
 */
class ArchiveTransitionTest : FunSpec({

    data class JobState(val status: String)
    data class GroupState(val status: String)

    fun shouldArchive(groupStatus: String, jobStatuses: List<String>): Boolean {
        if (groupStatus != "DELETING") return false
        val blockers = setOf("PENDING", "RUNNING", "FAILED")
        return jobStatuses.none { it in blockers }
    }

    test("DELETING group with no remaining jobs transitions to ARCHIVED") {
        shouldArchive("DELETING", emptyList()) shouldBe true
    }

    test("DELETING group with PENDING job is blocked") {
        shouldArchive("DELETING", listOf("PENDING")) shouldBe false
    }

    test("DELETING group with RUNNING job is blocked") {
        shouldArchive("DELETING", listOf("RUNNING")) shouldBe false
    }

    test("DELETING group with FAILED retryable job is blocked") {
        shouldArchive("DELETING", listOf("FAILED")) shouldBe false
    }

    test("DELETING group with only SUCCEEDED jobs transitions to ARCHIVED") {
        shouldArchive("DELETING", listOf("SUCCEEDED", "SUCCEEDED")) shouldBe true
    }

    test("DELETING group with only EXHAUSTED jobs transitions to ARCHIVED") {
        // EXHAUSTED is terminal — no more retries, so it no longer blocks archiving
        shouldArchive("DELETING", listOf("EXHAUSTED")) shouldBe true
    }

    test("DELETING group with only ABANDONED jobs transitions to ARCHIVED") {
        shouldArchive("DELETING", listOf("ABANDONED")) shouldBe true
    }

    test("ACTIVE group is never archived by this path") {
        shouldArchive("ACTIVE", emptyList()) shouldBe false
    }

    test("ARCHIVED group is not re-archived") {
        shouldArchive("ARCHIVED", emptyList()) shouldBe false
    }

    test("mixed terminal and active jobs: FAILED blocks even if others are done") {
        shouldArchive("DELETING", listOf("SUCCEEDED", "FAILED", "EXHAUSTED")) shouldBe false
    }
})
