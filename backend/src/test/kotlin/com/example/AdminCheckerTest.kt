package com.example

import com.example.checkers.AdminCheckerExecutorFactory
import com.example.config.KoinTenantCodeInjector
import com.example.config.RequestContext
import com.example.config.appModule
import graphql.schema.idl.RuntimeWiring
import graphql.schema.idl.SchemaGenerator
import graphql.schema.idl.SchemaParser
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.http.ContentType
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.koin.dsl.koinApplication
import viaduct.engine.api.EngineSchema
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder
import viaduct.service.api.ExecutionInput
import viaduct.service.api.SchemaId
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import java.util.concurrent.atomic.AtomicInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AdminCheckerTest {
    private val application = koinApplication { modules(appModule("http://database.test", "unused")) }
    private val scopes = setOf("admin", "default", "public", "github", "asana", "discord", "google")
    private lateinit var schema: EngineSchema
    private val viaduct = ViaductBuilder()
        .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(KoinTenantCodeInjector(application.koin)))
        .withScopedSchemas(listOf(SchemaScopeInfo.Scoped("admin", scopes)))
        .withCheckerExecutorFactoryCreator {
            schema = it
            AdminCheckerExecutorFactory()
        }
        .build()

    @AfterAll
    fun close() {
        application.koin.getOrNull<HttpClient>()?.close()
        application.close()
    }

    @Test
    fun `every migrated admin guard is declared in the schema without restricting admin or self`() {
        val protectedFields = listOf(schema.schema.queryType, requireNotNull(schema.schema.mutationType)).flatMap { type ->
            type.fieldDefinitions.filter { it.hasAppliedDirective("requiresAdmin") }.map { it.name }
        }.toSet()
        protectedFields shouldBe setOf(
            "pendingOnboardingRequests", "addGroupMember", "updatePerson", "approveOnboardingRequest",
            "setIdentity", "deleteUser", "reconcileToExistingUser", "allAssets", "reconcileToNewUser",
            "rejectOnboardingRequest", "deletePerson", "updateGroup", "groupPolicies", "users",
            "archiveGroup", "setUserAdmin", "persons", "clearGroup", "personExternalIdentities",
            "createPerson", "externalIdentities", "deleteGroup", "inviteUser", "mergePersons",
            "createGroup", "removeExternalIdentity", "impersonateUser",
        )
    }

    @Test
    fun `directives protect arbitrary field and object names without affecting unmarked fields`() {
        val schema = EngineSchema(SchemaGenerator().makeExecutableSchema(SchemaParser().parse("""
            directive @requiresAdmin on FIELD_DEFINITION | OBJECT
            type Query { renamed: String @requiresAdmin users: String }
            type Protected @requiresAdmin { value: String }
            type Ordinary { value: String }
        """), RuntimeWiring.newRuntimeWiring().build()))
        val factory = AdminCheckerExecutorFactory()
        listOf(
            factory.checkerExecutorForField(schema, "Query", "renamed") != null,
            factory.checkerExecutorForField(schema, "Query", "users") != null,
            factory.checkerExecutorForType(schema, "Protected") != null,
            factory.checkerExecutorForType(schema, "Ordinary") != null,
        ) shouldBe listOf(true, false, true, false)
    }

    @Test
    fun `non-admin and missing identities cannot write even with an admin schema and alias`() =
        withBackend { client, writes ->
            val results = listOf(requestContext(client, false), null).map { context ->
                val result = execute("""mutation {
                    renamed: setUserAdmin(input: {userId: "target", isAdmin: true}) { userErrors { message } }
                }""", context)
                val errors = (result["errors"] as List<*>).map { error ->
                    (error as Map<*, *>).let { it["message"] to it["path"] }
                }
                result["data"] to errors
            }
            (results to writes.get()) shouldBe (List(2) {
                null to listOf("java.lang.IllegalAccessException: Administrator access required" to listOf("renamed"))
            } to 0)
        }

    @Test
    fun `admins reach the resolver and retain business error payloads`() = withBackend { client, writes ->
        val result = execute("""mutation {
            setUserAdmin(input: {userId: "target", isAdmin: true}) { userErrors { message } }
        }""", requestContext(client, true))
        Triple(result["data"], result["errors"], writes.get()) shouldBe
            Triple(mapOf("setUserAdmin" to mapOf("userErrors" to emptyList<Any>())), null, 1)
    }

    @Test
    fun `non-admin query values are withheld by the checker`() = withBackend { client, _ ->
        val result = execute("{ users { id } }", requestContext(client, false))
        val errors = (result["errors"] as List<*>).map { (it as Map<*, *>)["message"] }
        (result["data"] to errors) shouldBe
            (null to listOf("java.lang.IllegalAccessException: Administrator access required"))
    }

    private fun withBackend(block: suspend (HttpClient, AtomicInteger) -> Unit) = testApplication {
        val writes = AtomicInteger()
        externalServices {
            hosts("http://database.test") {
                routing {
                    post("/graphql/v1") {
                        if ("mutation" in call.receiveText()) writes.incrementAndGet()
                        call.respondText("""{"data":{"setUserAdmin":true,"getAllUsersJson":[]}}""", ContentType.Application.Json)
                    }
                }
            }
        }
        block(client, writes)
    }

    private fun requestContext(client: HttpClient, admin: Boolean) = RequestContext(
        GraphQLRequestContext("caller", "unused", admin),
        AuthenticatedSupabaseClient(client, "unused", "http://database.test", "unused"),
    )

    private suspend fun execute(query: String, context: Any?): Map<String, Any?> =
        viaduct.execute(ExecutionInput.create(operationText = query, requestContext = context),
            SchemaId.Scoped("admin", scopes)).toSpecification()
}
