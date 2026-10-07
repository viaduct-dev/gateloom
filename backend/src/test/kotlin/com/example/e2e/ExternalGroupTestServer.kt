package com.example.e2e

import com.example.configureApplication
import com.example.checkers.AdminCheckerExecutorFactory
import com.example.checkers.GroupMembershipCheckerExecutorFactory
import com.example.checkers.TenantAccessCheckerExecutorFactory
import com.example.config.DelegatingTenantCodeInjector
import com.example.config.KoinTenantCodeInjector
import com.example.config.appModule
import com.example.resolvers.OrgTeamsQueryResolver
import com.example.resolvers.AvailableGitHubOrgsQueryResolver
import com.example.services.GroupService
import com.example.services.ViaAccessService
import com.example.sync.DiscordClient
import com.example.sync.GitHubOrgClient
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.*
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.options
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.statement.bodyAsText
import io.ktor.http.URLProtocol
import io.ktor.server.cio.CIO as ServerCIO
import io.ktor.server.engine.embeddedServer
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import viaduct.engine.api.EngineSchema
import viaduct.engine.api.spi.CheckerExecutor
import viaduct.engine.api.spi.CheckerExecutorFactory
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import java.net.URI

/** Runs the production HTTP handler and resolvers, without starting a background sync worker. */
internal class ExternalGroupTestServer : AutoCloseable {
    private val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    private val anonKey = requireNotNull(System.getenv("SUPABASE_ANON_KEY"))
    private val endpoint = URI(System.getenv("E2E_GRAPHQL_URL") ?: "http://localhost:10002/graphql")
    private val providers = WireMockServer(options().dynamicPort())
    private val http = HttpClient(CIO)
    private val injector = DelegatingTenantCodeInjector()
    private val container = koinApplication {
        modules(appModule(supabaseUrl, anonKey), module {
            single<HttpClient> { http }
            factory<DiscordClient?> { DiscordClient("fixture-token", http, providers.baseUrl() + "/api/v10") }
            factory<GitHubOrgClient?> { GitHubOrgClient("fixture-token", listOf("fixture-org"), http) }
            // Production constructs this resolver's client directly from env vars.
            factory { AvailableGitHubOrgsQueryResolver(get<GitHubOrgClient>(), get()) }
            factory { OrgTeamsQueryResolver(get<GitHubOrgClient>(), get()) }
        })
    }
    private val server by lazy {
        val koin = container.koin
        injector.delegate = KoinTenantCodeInjector(koin)
        val groupChecker = GroupMembershipCheckerExecutorFactory(koin.get<GroupService>())
        val tenantChecker = TenantAccessCheckerExecutorFactory(koin.get<ViaAccessService>())
        val viaduct = ViaductBuilder()
            .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(injector))
            .withScopedSchemas(listOf(
                SchemaScopeInfo.Scoped("public", setOf("public")),
                SchemaScopeInfo.Scoped("default", setOf("default", "public")),
                SchemaScopeInfo.Scoped("admin", setOf("default", "github", "asana", "discord", "google", "admin", "public")),
            ))
            .withCheckerExecutorFactoryCreator { _ ->
                object : CheckerExecutorFactory {
                    private val adminChecker = AdminCheckerExecutorFactory()
                    override fun checkerExecutorForField(schema: EngineSchema, typeName: String, fieldName: String): CheckerExecutor? =
                        adminChecker.checkerExecutorForField(schema, typeName, fieldName)
                            ?: groupChecker.checkerExecutorForField(schema, typeName, fieldName)
                            ?: tenantChecker.checkerExecutorForField(schema, typeName, fieldName)

                    override fun checkerExecutorForType(schema: EngineSchema, typeName: String): CheckerExecutor? =
                        adminChecker.checkerExecutorForType(schema, typeName)
                            ?: groupChecker.checkerExecutorForType(schema, typeName)
                            ?: tenantChecker.checkerExecutorForType(schema, typeName)
                }
            }
            .build()
        embeddedServer(ServerCIO, host = "127.0.0.1", port = endpoint.port) {
            configureApplication(supabaseUrl, anonKey, true, viaduct, injector, koin)
        }
    }

    fun start() {
        require(endpoint.host in setOf("localhost", "127.0.0.1")) { "Test server must use a local endpoint" }
        require(URI(supabaseUrl).host in setOf("localhost", "127.0.0.1")) { "Fixtures require local Supabase" }
        providers.start()
        providers.stubFor(get(urlPathEqualTo("/orgs/fixture-org/teams")).willReturn(okJson(
            """[{"id":123,"slug":"fixture-team","name":"Available GitHub team","members_count":2}]""",
        )))
        providers.stubFor(get(urlPathEqualTo("/api/v10/users/@me/guilds")).willReturn(okJson(
            """[{"id":"unregistered-guild","name":"Available Discord server"}]""",
        )))
        providers.stubFor(get(urlPathMatching("/api/v10/guilds/[^/]+/roles")).willReturn(okJson(
            """[{"id":"available-role","name":"Available Discord role","managed":false,"position":1}]""",
        )))
        // GitHubOrgClient uses a fixed public host. Redirect only that provider's
        // HTTP traffic; Supabase auth, database calls, and GraphQL remain real.
        http.plugin(HttpSend).intercept { request ->
            if (request.url.host == "api.github.com") {
                request.url.protocol = URLProtocol.HTTP
                request.url.host = "127.0.0.1"
                request.url.port = providers.port()
            }
            val response = execute(request)
            if (request.url.build().encodedPath == "/graphql/v1") {
                val body = jacksonObjectMapper().readTree(response.response.bodyAsText())
                check(body.has("data") || body.has("errors")) {
                    "Supabase GraphQL returned HTTP ${response.response.status.value}: " +
                        "code=${body["code"]}, message=${body["message"]}"
                }
            }
            response
        }
        server.start(wait = false)
    }

    override fun close() {
        server.stop(100, 1000)
        container.close()
        http.close()
        providers.stop()
    }

    fun failGitHub() {
        providers.stubFor(get(urlPathEqualTo("/orgs/fixture-org/teams"))
            .willReturn(serverError().withBody("GitHub unavailable")))
    }
}
