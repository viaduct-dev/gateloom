package com.example.e2e

import com.example.SupabaseService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID

/** Runs only against the disposable local fixture, alongside the Google browser simulation. */
@EnabledIfEnvironmentVariable(named = "E2E_PERSISTENCE", matches = "true")
class ModulePersistenceE2ETest {
    @Test
    fun `module storage preserves CRUD provider records RLS and concurrent queue operations`() = runBlocking<Unit> {
        val url = requireNotNull(System.getenv("SUPABASE_URL"))
        require(url.startsWith("http://127.0.0.1:")) { "Persistence E2E requires a disposable local fixture" }
        val anon = requireNotNull(System.getenv("SUPABASE_ANON_KEY"))
        val serviceKey = requireNotNull(System.getenv("SUPABASE_SERVICE_ROLE_KEY"))
        val serviceJwt = requireNotNull(System.getenv("SUPABASE_SERVICE_ROLE_JWT"))
        val http = HttpClient(CIO)
        val suffix = UUID.randomUUID().toString()
        val users = mutableListOf<String>()
        val people = mutableListOf<String>()
        val groups = mutableListOf<String>()
        val jdbcUrl = System.getenv("E2E_DATABASE_URL") ?: "jdbc:postgresql://127.0.0.1:54322/postgres"
        require(jdbcUrl.startsWith("jdbc:postgresql://127.0.0.1:"))
        val password = "LocalPersistenceTest123!"
        val service = SupabaseService(url, anon, http)
        val privileged = requireNotNull(service.createServiceClient(http))
        suspend fun user(admin: Boolean): Pair<String, String> {
            val email = "persistence-${UUID.randomUUID()}@example.test"
            val response = http.post("$url/auth/v1/admin/users") {
                header("apikey", serviceKey)
                bearerAuth(serviceJwt)
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("email", email); put("password", password); put("email_confirm", true)
                    put("app_metadata", buildJsonObject { put("is_admin", admin) })
                }.toString())
            }
            check(response.status.isSuccess()) { response.bodyAsText() }
            val id = Json.parseToJsonElement(response.bodyAsText()).jsonObject.getValue("id").jsonPrimitive.content
            users += id
            return id to email
        }
        try {
            val (ownerId, ownerEmail) = user(true)
            val (_, outsiderEmail) = user(false)
            val owner = service.createAuthenticatedClient(service.signIn(ownerEmail, password).accessToken, http)
            val outsider = service.createAuthenticatedClient(service.signIn(outsiderEmail, password).accessToken, http)
            val group = owner.createGroup("Docs \"editors\" $suffix", "A group", ownerId).also { groups += it.id }
            owner.getGroupById(group.id)?.name shouldBe group.name
            outsider.getGroupById(group.id) shouldBe null
            shouldThrow<Exception> { outsider.updateGroup(group.id, "unauthorized", null) }
            owner.updateGroup(group.id, "Renamed $suffix", null).name shouldBe "Renamed $suffix"
            shouldThrow<Exception> { outsider.claimNextSyncJob() }

            val person = owner.createPerson("Test \"person\"", "person-$suffix@example.test").also { people += it.id }
            owner.updatePerson(person.id, "Updated person", null).display_name shouldBe "Updated person"
            val member = owner.addGroupMember(group.id, person.id)
            owner.getGroupMemberById(member.id)?.person_id shouldBe person.id
            owner.getGroupMembers(group.id).any { it.person_id == person.id } shouldBe true
            owner.upsertPerson(ownerId, "Owner").auth_user_id shouldBe ownerId
            owner.upsertPerson(ownerId, "Owner again").id shouldBe owner.getPersonsByAuthUserId(listOf(ownerId)).single().id
            val identity = owner.upsertExternalIdentity(person.id, "github", "123-$suffix", "example", true)
            owner.upsertExternalIdentity(person.id, "github", "123-$suffix", "renamed").id shouldBe identity.id
            owner.getExternalIdentitiesForPerson(person.id).single().external_username shouldBe "renamed"

            val team = owner.createGitHubTeamGroup("example", "team-$suffix", "GitHub team")
            val org = owner.createGitHubOrgGroup("org-$suffix", "GitHub org")
            val asana = owner.createAsanaProjectGroup("asana-$suffix", "Asana project")
            val discord = owner.createDiscordOrgGroup("guild-$suffix", "Discord server")
            val role = owner.createDiscordServerRoleGroup(discord.first.id, "role-$suffix", "Discord role")
            val google = owner.createGoogleOrgGroup("workspace-$suffix.example.test", "Workspace")
            val docs = owner.registerGoogleGroup("example.test", "docs-$suffix", "docs-$suffix@example.test", "Docs group")
            owner.getGitHubTeamGroups().any { it.first.id == team.first.id } shouldBe true
            owner.getGitHubOrgGroups().any { it.first.id == org.first.id } shouldBe true
            owner.getAsanaProjectGroups().any { it.first.id == asana.first.id } shouldBe true
            owner.getDiscordOrgGroups().any { it.first.id == discord.first.id } shouldBe true
            owner.getDiscordServerRoleGroupsByServer(discord.first.id).single().second.id shouldBe role.second.id
            owner.getGoogleOrgGroups().any { it.first.id == google.first.id } shouldBe true
            owner.getGoogleGroups().any { it.first.id == docs.first.id } shouldBe true
            val githubPolicy = owner.createGitHubTeamMembership(team.first.id, group.id, "MEMBER")
            owner.upsertGitHubTeamMembership(team.first.id, group.id, "MAINTAINER").permission shouldBe "MAINTAINER"
            owner.createGitHubOrgMembership(org.first.id, group.id, "MEMBER")
            owner.createAsanaProjectMembership(asana.first.id, group.id, "EDITOR")
            owner.createDiscordOrgMembership(discord.first.id, group.id, "MEMBER")
            owner.createDiscordServerRoleMembership(role.first.id, group.id)
            owner.createGoogleOrgMembership(google.first.id, group.id, "MEMBER")
            val docsPolicy = owner.createGoogleGroupMembership(docs.first.id, group.id)
            owner.getGoogleOrgMembershipById(docsPolicy.id)?.group_id shouldBe group.id
            owner.deleteGoogleGroupMembership(docsPolicy.id) shouldBe true
            owner.getGoogleOrgMembershipById(docsPolicy.id) shouldBe null
            owner.updateMembershipSyncStatus(team.first.id, "HEALTHY")
            owner.getPolicySummaryForGroup(group.id).first { it.id == githubPolicy.id }.sync_status shouldBe "HEALTHY"
            owner.insertAuditEvent(ownerId, "TEST", "Group", group.id, """{"name":"after"}""")

            val job1 = privileged.createSyncJob(team.first.id, "GITHUB_TEAM", "github", "RECONCILE_ASSET")
            val enqueued = coroutineScope {
                (1..8).map { async { privileged.createSyncJob(team.first.id, "GITHUB_TEAM", "github", "RECONCILE_ASSET") } }.awaitAll()
            }
            enqueued.map { it.id }.distinct() shouldBe listOf(job1.id)
            val secondTeam = owner.createGitHubTeamGroup("example", "second-team-$suffix", "Second team")
            val job2 = privileged.createSyncJob(secondTeam.first.id, "GITHUB_TEAM", "github", "RECONCILE_ASSET")
            privileged.claimNextSyncJob("ASANA_PROJECT") shouldBe null
            val claims = coroutineScope {
                (1..8).map { async { privileged.claimNextSyncJob("GITHUB_TEAM") } }.awaitAll().filterNotNull()
            }
            claims.map { it.id }.toSet() shouldBe setOf(job1.id, job2.id)
            claims.size shouldBe 2
            privileged.updateSyncJob(job1.id, "FAILED", nextRetryAt = Instant.now().plusSeconds(3600).toString())
            privileged.claimNextSyncJob("GITHUB_TEAM") shouldBe null
            privileged.updateSyncJob(job1.id, "FAILED", nextRetryAt = Instant.EPOCH.toString())
            privileged.claimNextSyncJob("GITHUB_TEAM")?.id shouldBe job1.id
            privileged.updateSyncJob(job1.id, "SUCCEEDED")
            privileged.getSyncJobById(job1.id)?.completed_at shouldNotBe null
            owner.getLatestSyncJobForExternalGroup(team.first.id)?.id shouldBe job1.id
            owner.getLatestSyncJobForExternalGroup(UUID.randomUUID().toString()) shouldBe null

            val source = owner.createPerson("Merge source", null).also { people += it.id }
            owner.addGroupMember(group.id, source.id)
            owner.upsertExternalIdentity(source.id, "github", "source-$suffix", "source")
            // Conflicting membership fails after the function begins, rolling back all changes.
            shouldThrow<Exception> { owner.mergePersons(person.id, source.id) }
            owner.getPersonById(source.id) shouldNotBe null
            owner.getExternalIdentitiesForPerson(source.id).size shouldBe 1
            owner.removeGroupMember(group.id, person.id)
            owner.removeExternalIdentity(identity.id)
            owner.mergePersons(person.id, source.id) shouldBe true
            owner.getPersonById(source.id) shouldBe null
            owner.getExternalIdentitiesForPerson(person.id).single().external_username shouldBe "source"
            owner.deleteGroupAndDependencies(group.id)
            owner.getGroupById(group.id) shouldBe null
            owner.getGitHubTeamMembershipsByGroup(team.first.id) shouldBe emptyList()
        } finally {
            try {
                // Fixture cleanup uses SQL so failed application operations cannot strand
                // records or change the next browser test's provider counts.
                DriverManager.getConnection(jdbcUrl, "postgres", "postgres").use { db ->
                    db.autoCommit = false
                    fun deleteRows(table: String, column: String, ids: List<String>) {
                        db.prepareStatement("DELETE FROM $table WHERE $column = ANY(?::uuid[])").use {
                            it.setArray(1, db.createArrayOf("uuid", ids.toTypedArray()))
                            it.executeUpdate()
                        }
                    }
                    val assets = db.prepareStatement("SELECT _uuid_id FROM core.external_groups WHERE external_id LIKE ?").use {
                        it.setString(1, "%$suffix%")
                        it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
                    }
                    deleteRows("core.sync_jobs", "external_group_id", assets)
                    val accesses = db.prepareStatement("SELECT _uuid_id FROM core.external_group_accesses WHERE external_group_id = ANY(?::uuid[])").use {
                        it.setArray(1, db.createArrayOf("uuid", assets.toTypedArray()))
                        it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
                    }
                    for (table in listOf("github.github_team_memberships", "github.github_org_memberships",
                        "asana.asana_project_memberships", "discord.discord_org_memberships",
                        "discord.discord_server_role_memberships", "google.google_org_memberships")) deleteRows(table, "id", accesses)
                    deleteRows("core.external_group_accesses", "external_group_id", assets)
                    deleteRows("discord.discord_server_role_groups", "external_group_id", assets)
                    for (table in listOf("github.github_team_groups", "github.github_org_groups", "asana.asana_project_groups",
                        "discord.discord_org_groups", "google.google_org_groups")) deleteRows(table, "id", assets)
                    deleteRows("core.external_groups", "_uuid_id", assets)
                    deleteRows("core.groups", "_uuid_id", groups)
                    val userPeople = db.prepareStatement("SELECT _uuid_id FROM core.persons WHERE auth_user_id = ANY(?::uuid[])").use {
                        it.setArray(1, db.createArrayOf("uuid", users.toTypedArray()))
                        it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
                    }
                    val allPeople = (people + userPeople).distinct()
                    deleteRows("core.group_members", "person_id", allPeople)
                    deleteRows("core.external_identities", "person_id", allPeople)
                    deleteRows("core.persons", "_uuid_id", allPeople)
                    db.commit()
                }
                for (id in users) {
                    val response = http.delete("$url/auth/v1/admin/users/$id") {
                        header("apikey", serviceKey); bearerAuth(serviceJwt)
                    }
                    check(response.status.isSuccess()) { response.bodyAsText() }
                }
            } finally { http.close() }
        }
    }
}
