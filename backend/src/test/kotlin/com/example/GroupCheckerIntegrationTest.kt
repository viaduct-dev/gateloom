package com.example

import com.example.checkers.AdminCheckerExecutorFactory
import com.example.checkers.GroupMembershipCheckerExecutorFactory
import com.example.checkers.TenantAccessCheckerExecutorFactory
import com.example.config.KoinTenantCodeInjector
import com.example.config.RequestContext
import com.example.config.appModule
import com.example.services.AuthService
import com.example.services.GroupService
import com.example.services.ViaAccessService
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.*
import org.koin.dsl.koinApplication
import viaduct.engine.api.EngineSchema
import viaduct.engine.api.spi.CheckerExecutor
import viaduct.engine.api.spi.CheckerExecutorFactory
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder
import viaduct.service.api.ExecutionInput
import viaduct.service.api.SchemaId
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import java.net.URI
import java.util.Base64
import java.util.UUID

/** Real Supabase Auth, pg_graphql, RLS, resolvers, and all three production checker factories. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GroupCheckerIntegrationTest {
    private val url = (System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321").also {
        require(URI(it).host in setOf("localhost", "127.0.0.1")) { "Fixtures require local Supabase" }
    }
    private val anonKey = requireNotNull(System.getenv("SUPABASE_ANON_KEY"))
    private val serviceKey = requireNotNull(System.getenv("SUPABASE_SERVICE_ROLE_KEY"))
    private val serviceJwt = System.getenv("SUPABASE_SERVICE_ROLE_JWT") ?: serviceKey
    private val container = koinApplication { modules(appModule(url, anonKey)) }
    private val http = container.koin.get<HttpClient>()
    private val supabase = container.koin.get<SupabaseService>()
    private val auth = container.koin.get<AuthService>()
    private val mapper = jacksonObjectMapper()
    private val fixture = UUID.randomUUID().toString()
    private val userIds = mutableListOf<String>()
    private val personIds = mutableListOf<String>()
    private val groupIds = mutableListOf<String>()
    private val scopes = setOf("default", "admin", "public", "github", "asana", "discord", "google")
    private val viaduct = ViaductBuilder()
        .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(KoinTenantCodeInjector(container.koin)))
        .withScopedSchemas(listOf(SchemaScopeInfo.Scoped("admin", scopes)))
        .withCheckerExecutorFactoryCreator {
            object : CheckerExecutorFactory {
                private val admin = AdminCheckerExecutorFactory()
                private val group = GroupMembershipCheckerExecutorFactory(container.koin.get<GroupService>())
                private val tenant = TenantAccessCheckerExecutorFactory(container.koin.get<ViaAccessService>())

                override fun checkerExecutorForField(schema: EngineSchema, typeName: String, fieldName: String): CheckerExecutor? =
                    admin.checkerExecutorForField(schema, typeName, fieldName)
                        ?: group.checkerExecutorForField(schema, typeName, fieldName)
                        ?: tenant.checkerExecutorForField(schema, typeName, fieldName)

                override fun checkerExecutorForType(schema: EngineSchema, typeName: String): CheckerExecutor? =
                    admin.checkerExecutorForType(schema, typeName)
                        ?: group.checkerExecutorForType(schema, typeName)
                        ?: tenant.checkerExecutorForType(schema, typeName)
            }
        }.build()
    private lateinit var adminToken: String
    private lateinit var memberToken: String
    private lateinit var memberGroup: String
    private lateinit var privateGroup: String

    @BeforeAll
    fun fixtures() = runBlocking<Unit> {
        val password = "Checker-fixture-password-123!"
        val adminEmail = "checker-admin-$fixture@example.com"
        val admin = supabase.signUp(adminEmail, password).also { userIds += it.user.id }
        val promoted = http.put("$url/auth/v1/admin/users/${admin.user.id}") {
            header("Authorization", "Bearer $serviceJwt")
            header("apikey", serviceKey)
            contentType(ContentType.Application.Json)
            setBody("""{"app_metadata":{"is_admin":true}}""")
        }
        check(promoted.status.value == 200) { "Could not promote fixture administrator" }
        adminToken = supabase.signIn(adminEmail, password).accessToken
        val member = supabase.signUp("checker-member-$fixture@example.com", password).also { userIds += it.user.id }
        memberToken = member.accessToken
        person(admin.user.id)
        val memberPerson = person(member.user.id)
        memberGroup = insert("groups", """{"name":"checker-member-$fixture","created_by":"${member.user.id}"}""")
            .also { groupIds += it }
        privateGroup = insert("groups", """{"name":"checker-private-$fixture","created_by":"${admin.user.id}"}""")
            .also { groupIds += it }
        val members = read("group_members?group_id=eq.$memberGroup&person_id=eq.$memberPerson")
        if (members.isEmpty()) insert("group_members", """{"group_id":"$memberGroup","person_id":"$memberPerson"}""")
    }

    @AfterAll
    fun cleanup() = runBlocking<Unit> {
        try {
            for (id in groupIds) {
                remove("group_members?group_id=eq.$id")
                remove("groups?_uuid_id=eq.$id")
            }
            for (id in personIds) remove("persons?_uuid_id=eq.$id")
            for (id in userIds) {
                val result = http.delete("$url/auth/v1/admin/users/$id") {
                    header("Authorization", "Bearer $serviceJwt")
                    header("apikey", serviceKey)
                }
                check(result.status.value in 200..299) { "Could not remove fixture identity" }
            }
        } finally {
            http.close()
            container.close()
        }
    }

    @Test
    fun `member reads their group and the group checker consults live database visibility`() = runBlocking<Unit> {
        val context = context(memberToken)
        val result = execute("{ group(id: \"${globalId(memberGroup)}\") { id name } }", context)
        Triple(result["data"], result["errors"], context.cachedVisibleGroupIds?.let {
            memberGroup in it && privateGroup !in it
        }) shouldBe Triple(mapOf("group" to mapOf("id" to globalId(memberGroup), "name" to "checker-member-$fixture")), null, true)
    }

    @Test
    fun `ordinary user cannot read another group through the query or node lookup`() = runBlocking<Unit> {
        val query = execute("{ group(id: \"${globalId(privateGroup)}\") { id name } }", context(memberToken))
        val node = execute("{ node(id: \"${globalId(privateGroup)}\") { ... on Group { id name } } }", context(memberToken))
        val nodeData = node["data"] as? Map<*, *>
        Triple(query["data"], nodeData?.get("node"), (node["errors"] as? List<*>)?.isNotEmpty()) shouldBe
            Triple(mapOf("group" to null), null, true)
    }

    @Test
    fun `administrator can read a group without being a member`() = runBlocking<Unit> {
        val context = context(adminToken)
        val adminPerson = read("persons?auth_user_id=eq.${context.graphQLContext.userId}").single()["_uuid_id"].asText()
        val memberships = read("group_members?group_id=eq.$memberGroup&person_id=eq.$adminPerson")
        val result = execute("{ group(id: \"${globalId(memberGroup)}\") { id name } }", context)
        Triple(result["data"], result["errors"], memberships.isEmpty()) shouldBe
            Triple(mapOf("group" to mapOf("id" to globalId(memberGroup), "name" to "checker-member-$fixture")), null, true)
    }

    @Test
    fun `ordinary user cannot grant themselves admin through an admin schema`() = runBlocking<Unit> {
        val context = context(memberToken)
        val result = execute("""mutation {
            setUserAdmin(input: {userId: "${context.graphQLContext.userId}", isAdmin: true}) { userErrors { message } }
        }""", context)
        val messages = (result["errors"] as? List<*>)?.map { (it as Map<*, *>)["message"] }
        Triple(result["data"], messages, auth.createRequestContext(memberToken).isAdmin) shouldBe
            Triple(null, listOf("java.lang.IllegalAccessException: Administrator access required"), false)
    }

    private suspend fun context(token: String): RequestContext = RequestContext(
        auth.createRequestContext(token), supabase.createAuthenticatedClient(token, http),
    )

    private suspend fun execute(query: String, context: RequestContext): Map<String, Any?> =
        viaduct.execute(ExecutionInput.create(operationText = query, requestContext = context),
            SchemaId.Scoped("admin", scopes)).toSpecification()

    private fun globalId(id: String) = Base64.getEncoder().encodeToString("Group:$id".toByteArray())

    private suspend fun person(userId: String): String {
        val existing = read("persons?auth_user_id=eq.$userId")
        return (existing.singleOrNull()?.get("_uuid_id")?.asText()
            ?: insert("persons", """{"display_name":"Checker fixture","auth_user_id":"$userId"}"""))
            .also { personIds += it }
    }

    private suspend fun insert(table: String, body: String): String {
        val response = http.databasePost("$url/database/$table") {
            header("apikey", serviceKey)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        check(response.status.value == 201) { "Fixture insert failed for $table: ${response.bodyAsText()}" }
        return mapper.readTree(response.bodyAsText())[0]["_uuid_id"].asText()
    }

    private suspend fun read(resource: String) = http.databaseGet("$url/database/$resource") {
        header("apikey", serviceKey)
    }.let {
        check(it.status.value == 200) { "Fixture read failed for $resource: ${it.bodyAsText()}" }
        mapper.readTree(it.bodyAsText()).toList()
    }

    private suspend fun remove(resource: String) {
        val response = http.databaseDelete("$url/database/$resource") { header("apikey", serviceKey) }
        check(response.status.value in 200..299) { "Fixture cleanup failed for $resource" }
    }
}
