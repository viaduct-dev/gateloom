package com.example

import com.example.checkers.AdminCheckerExecutorFactory

import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.RequestContext
import com.example.config.appModule
import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.http.content.TextContent
import io.ktor.server.cio.CIO as ServerCIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.http.ContentType
import java.util.concurrent.TimeUnit
import java.io.File
import java.sql.DriverManager
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.flywaydb.core.Flyway
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder
import viaduct.service.api.ExecutionInput
import viaduct.service.api.SchemaId
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory

/**
 * Executes the actual frontend queries through Gateloom's resolvers and pg-persistence
 * against real pg_graphql, after upgrading a populated historical database.
 * Only HTTP is replaced: every response is produced by PostgreSQL, never a canned fixture.
 */
class MigratedPageIntegrationTest : FunSpec({
    val enabled = System.getProperty("production.schema.upgrade.test.enabled") == "true"
    val adminUrl = System.getenv("MIGRATION_UPGRADE_DATABASE_URL")
        ?: "jdbc:postgresql://127.0.0.1:54322/postgres"
    // Provisioning Supabase's extension permissions requires its local administrator.
    val user = System.getenv("MIGRATION_UPGRADE_DATABASE_ADMIN_USER") ?: "supabase_admin"
    val password = System.getenv("MIGRATION_UPGRADE_DATABASE_PASSWORD") ?: "postgres"
    val database = "gateloom_pages_" + UUID.randomUUID().toString().replace("-", "")
    val jdbcUrl = adminUrl.withDatabase(database)
    val migrations = File("../schema/migrations/core").absolutePath
    val mapper = jacksonObjectMapper()
    val adminId = "00000000-0000-0000-0000-000000000001"
    val serverId = "b0000000-0000-0000-0000-000000000001"
    val roleId = "b0000000-0000-0000-0000-000000000002"
    val claims = """{"sub":"$adminId","role":"authenticated","app_metadata":{"is_admin":true}}"""
    val delayDescriptionReads = AtomicBoolean(false)

    fun connection() = DriverManager.getConnection(jdbcUrl, user, password)
    fun flyway() = Flyway.configure().dataSource(jdbcUrl, user, password)
        .locations("filesystem:$migrations")

    val http = HttpClient(MockEngine { request ->
        check(request.url.encodedPath == "/graphql/v1") { "Unexpected non-GraphQL request: ${request.url}" }
        val body = mapper.readTree((request.body as TextContent).text)
        val response = connection().use { connection ->
            connection.autoCommit = false
            connection.createStatement().use { it.execute("SET LOCAL ROLE authenticated") }
            connection.prepareStatement("SELECT set_config('request.jwt.claims', ?, true)").use {
                it.setString(1, claims)
                it.execute()
            }
            val result = connection.prepareStatement(
                """SELECT graphql.resolve(query := ?, variables := ?::jsonb, "operationName" := ?)::text""",
            ).use {
                it.setString(1, body["query"].asText())
                it.setString(2, body["variables"]?.toString() ?: "{}")
                it.setString(3, body["operationName"]?.takeUnless(JsonNode::isNull)?.asText())
                it.executeQuery().use { rows -> check(rows.next()); rows.getString(1) }
            }
            connection.commit()
            result
        }
        if (delayDescriptionReads.get() && body["query"].asText().contains("{description}")) delay(100)
        respond(response, headers = headersOf(HttpHeaders.ContentType, "application/json"))
    })
    val injector = DelegatingTenantCodeInjector()
    val container = koinApplication {
        modules(appModule("http://database.test", "local-key"), module { single<HttpClient> { http } })
    }
    injector.delegate = KoinTenantCodeInjector(container.koin)
    val scopes = setOf("default", "github", "asana", "discord", "google", "admin", "public")
    val viaduct by lazy {
        ViaductBuilder()
            .withCheckerExecutorFactoryCreator { AdminCheckerExecutorFactory() }
            .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(injector))
            .withScopedSchemas(listOf(SchemaScopeInfo.Scoped("admin", scopes)))
            .build()
    }
    val client = AuthenticatedSupabaseClient(http, "local-token", "http://database.test", "local-key")

    fun frontendDocument(constant: String): String {
        val source = File("../src/lib/graphql.ts").readText()
        check("export const $constant = `" in source) { "Missing frontend document $constant" }
        val document = source
            .substringAfter("export const $constant = `")
            .substringBefore("`;")
        return Regex("""\$\{([A-Z_]+)}""").replace(document) { match ->
            frontendDocument(match.groupValues[1])
        }
    }

    suspend fun execute(query: String, variables: Map<String, Any?> = emptyMap()): JsonNode {
        val result = withTimeout(15_000) {
            viaduct.execute(
                ExecutionInput.create(
                    operationText = query,
                    variables = variables,
                    requestContext = RequestContext(GraphQLRequestContext(adminId, "local-token", true), client),
                ),
                SchemaId.Scoped("admin", scopes),
            )
        }
        val response = mapper.valueToTree<JsonNode>(result.toSpecification())
        response["errors"]?.toString() shouldBe null
        return response["data"]
    }

    suspend fun page(constant: String, variables: Map<String, Any?> = mapOf("first" to 50, "nestedFirst" to 10)): JsonNode {
        val query = frontendDocument(constant)
        check(query.trimStart().startsWith("query ")) { "Missing frontend query $constant" }
        return execute(query, variables)
    }

    fun seedBatchGroups() {
        connection().use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("""
                    INSERT INTO public.persons (_uuid_id, display_name, email)
                    SELECT gen_random_uuid(), 'Batch member ' || i, 'batch-' || i || '@example.com'
                    FROM generate_series(1, 6) AS i
                    WHERE NOT EXISTS (SELECT 1 FROM public.persons WHERE email = 'batch-' || i || '@example.com');
                    INSERT INTO public.groups (_uuid_id, name, created_by)
                    SELECT gen_random_uuid(), 'Batch group ' || i, '$adminId'::uuid
                    FROM generate_series(1, 6) AS i
                    WHERE NOT EXISTS (SELECT 1 FROM public.groups WHERE name = 'Batch group ' || i);
                    INSERT INTO public.group_members (group_id, person_id)
                    SELECT g._uuid_id, p._uuid_id FROM public.groups g CROSS JOIN public.persons p
                    WHERE g.name LIKE 'Batch group %' AND p.display_name LIKE 'Batch member %'
                    ON CONFLICT (group_id, person_id) DO NOTHING;
                """.trimIndent())
            }
        }
    }

    beforeSpec {
        if (!enabled) return@beforeSpec
        require(adminUrl.startsWith("jdbc:postgresql://127.0.0.1:") ||
            adminUrl.startsWith("jdbc:postgresql://localhost:")) { "Only local databases are allowed" }
        DriverManager.getConnection(adminUrl, user, password).use {
            it.createStatement().use { it.execute("""CREATE DATABASE "$database" """) }
        }
        connection().use {
            it.bootstrapSupabaseContract()
            it.createStatement().use {
                it.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO authenticated")
            }
        }
        flyway().target("20260730000000").load().migrate()
        connection().use { it.seedProductionData() }
        flyway().load().migrate()
        connection().use { connection ->
            connection.createStatement().use {
                it.execute("""
                    -- Supabase normally provides these grants when provisioning a database.
                    GRANT USAGE ON SCHEMA graphql, auth TO authenticated;
                    INSERT INTO public.external_groups (_uuid_id, group_type, tenant_name, external_id, name)
                    VALUES ('$serverId', 'DISCORD_ORG', 'discord', 'guild-1', 'Test server'),
                           ('$roleId', 'DISCORD_SERVER_ROLE', 'discord', 'role-1', 'Test role');
                    INSERT INTO public.discord_org_groups (id, guild_id, guild_name) VALUES ('$serverId', 'guild-1', 'Test server');
                    INSERT INTO public.discord_server_role_groups (external_group_id, server_id, role_id, role_name)
                    VALUES ('$roleId', '$serverId', 'role-1', 'Test role');
                """.trimIndent())
            }
        }

    }

    afterSpec {
        http.close()
        container.close()
        if (enabled) DriverManager.getConnection(adminUrl, user, password).use {
            it.createStatement().use { it.execute("""DROP DATABASE IF EXISTS "$database" WITH (FORCE)""") }
        }
    }

    test("external groups page includes registered Discord roles") {
        if (!enabled) return@test
        val data = page("GET_EXTERNAL_GROUPS_PAGE")
        data["discordServerRoles"].map { it["name"].asText() } shouldContain "Test role"
        data["groups"]["edges"].map { it["node"]["name"].asText() } shouldContain "Production group"
    }

    test("groups page includes members and external access grants") {
        if (!enabled) return@test
        val data = page("GET_GROUPS_WITH_SUMMARY")
        val group = data["groups"]["edges"].map { it["node"] }
            .single { it["name"].asText() == "Production group" }
        group["members"]["edges"].map { it["node"]["person"]["displayName"].asText() } shouldContain "Production member"
        group["externalAccesses"]["edges"].map { it["node"]["externalGroup"]["name"].asText() } shouldContain "Production team"
    }

    test("React pages combine requests over live Viaduct HTTP against the migrated database") {
        if (!enabled) return@test
        // The shared Supabase can have an older schema. Serve the isolated database
        // through a real Viaduct HTTP endpoint to exercise the actual React queries.
        // Identity is fixed here; browser E2E tests cover Supabase authentication.
        val server = embeddedServer(ServerCIO, host = "127.0.0.1", port = 0) {
            routing {
                post("/graphql") {
                    check(call.request.headers["Authorization"] == "Bearer token-123")
                    val request = mapper.readTree(call.receiveText())
                    val result = viaduct.execute(
                        ExecutionInput.create(
                            operationText = request["query"].asText(),
                            variables = mapper.convertValue(request["variables"], object : TypeReference<Map<String, Any?>>() {}) ?: emptyMap(),
                            requestContext = RequestContext(GraphQLRequestContext(adminId, "local-token", true), client),
                        ),
                        SchemaId.Scoped("admin", scopes),
                    )
                    call.respondText(mapper.writeValueAsString(result.toSpecification()), ContentType.Application.Json)
                }
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().single().port
            val process = ProcessBuilder("node", "node_modules/vitest/vitest.mjs", "run", "src/test/migrated-page-http.test.tsx")
                .directory(File(".."))
                .redirectErrorStream(true)
                .inheritIO()
                .apply { environment()["GATELOOM_PAGE_TEST_ENDPOINT"] = "http://127.0.0.1:$port/graphql" }
                .start()
            try {
                check(process.waitFor(60, TimeUnit.SECONDS)) { "Frontend HTTP tests timed out" }
                process.exitValue() shouldBe 0
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        } finally {
            server.stop(100, 1000)
        }
    }

    test("Discord role lookup and creation use the migrated entity name") {
        if (!enabled) return@test
        client.getDiscordServerRoleGroupById(roleId)?.role_name shouldBe "Test role"
        client.getDiscordServerRoleGroupsByServer(serverId).map { it.second.role_name } shouldContain "Test role"
        val created = client.createDiscordServerRoleGroup(serverId, "role-2", "Second role")
        client.getDiscordServerRoleGroupById(created.first.id)?.role_name shouldBe "Second role"
    }

    test("a page can hydrate more members than pg_graphql returns in one batch") {
        if (!enabled) return@test
        seedBatchGroups()
        val names = (1..6).map { "Batch member $it" }

        val data = page("GET_GROUPS_WITH_SUMMARY")
        val groups = data["groups"]["edges"].map { it["node"] }
            .filter { it["name"].asText().startsWith("Batch group ") }
        groups.size shouldBe 6
        groups.forEach { group ->
            group["members"]["edges"].map { it["node"]["person"]["displayName"].asText() }
                .shouldContainAll(names)
        }
    }
    test("connection nodes and edges return the same persisted rows") {
        if (!enabled) return@test
        val data = execute("""
            query {
                groups(first: 20) {
                    nodes { id name }
                    edges { node { id name } }
                }
            }
        """.trimIndent())
        data["groups"]["nodes"].toList() shouldBe data["groups"]["edges"].map { it["node"] }
    }

    test("nodes and edges hydrate different selections of the same persisted node") {
        if (!enabled) return@test
        seedBatchGroups()
        delayDescriptionReads.set(true)
        try {
            val data = execute("""
                query { groups(first: 20) { nodes { id name } edges { node { id description } } } }
            """.trimIndent())["groups"]
            val group = data["nodes"].single { it["name"].asText() == "Production group" }
            val edge = data["edges"].map { it["node"] }.single { it["id"] == group["id"] }
            edge["description"].asText() shouldBe "Seeded before schema conversion"
        } finally {
            delayDescriptionReads.set(false)
        }
    }

    test("root connections continue and page backwards with Viaduct cursors") {
        if (!enabled) return@test
        seedBatchGroups()
        val first = execute("""
            query { groups(first: 1) { edges { node { id } } pageInfo { endCursor } } }
        """.trimIndent())["groups"]
        val next = execute("""
            query(${'$'}after: String!) {
                groups(first: 1, after: ${'$'}after) {
                    edges { node { id } }
                    pageInfo { startCursor hasPreviousPage }
                }
            }
        """.trimIndent(), mapOf("after" to first["pageInfo"]["endCursor"].asText()))["groups"]
        val previous = execute("""
            query(${'$'}before: String!) {
                groups(last: 1, before: ${'$'}before) { edges { node { id } } }
            }
        """.trimIndent(), mapOf("before" to next["pageInfo"]["startCursor"].asText()))["groups"]
        previous["edges"] shouldBe first["edges"]
    }

    test("nested aliases keep their independent page sizes") {
        if (!enabled) return@test
        seedBatchGroups()
        val data = execute("""
            query {
                groups(first: 20) {
                    edges { node {
                        name
                        one: members(first: 1) { edges { node { id } } }
                        two: members(first: 2) { edges { node { id } } }
                    } }
                }
            }
        """.trimIndent())
        val groups = data["groups"]["edges"].map { it["node"] }
            .filter { it["name"].asText().startsWith("Batch group ") }
        groups.map { it["one"]["edges"].size() to it["two"]["edges"].size() } shouldBe List(6) { 1 to 2 }
    }

    test("nested connections continue and page backwards with Viaduct cursors") {
        if (!enabled) return@test
        seedBatchGroups()
        val group = execute("""
            query {
                groups(first: 20) {
                    edges { node { id name members(first: 1) { edges { node { id } } pageInfo { endCursor } } } }
                }
            }
        """.trimIndent())["groups"]["edges"].map { it["node"] }
            .first { it["name"].asText().startsWith("Batch group ") }
        val next = execute("""
            query(${'$'}id: ID!, ${'$'}after: String!) {
                group(id: ${'$'}id) {
                    members(first: 1, after: ${'$'}after) { edges { node { id } } pageInfo { startCursor } }
                }
            }
        """.trimIndent(), mapOf("id" to group["id"].asText(), "after" to group["members"]["pageInfo"]["endCursor"].asText()))["group"]["members"]
        val previous = execute("""
            query(${'$'}id: ID!, ${'$'}before: String!) {
                group(id: ${'$'}id) { members(last: 1, before: ${'$'}before) { edges { node { id } } } }
            }
        """.trimIndent(), mapOf("id" to group["id"].asText(), "before" to next["pageInfo"]["startCursor"].asText()))["group"]["members"]
        previous["edges"] shouldBe group["members"]["edges"]
    }

})
