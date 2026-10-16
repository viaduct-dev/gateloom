package com.example

import com.example.checkers.TenantAccessCheckerExecutorFactory
import com.example.config.RequestContext
import com.example.tenants.google.GoogleGroupMembershipsResolver
import com.example.tenants.google.GoogleGroupLatestSyncJobResolver
import com.example.tenants.google.GoogleGroupsQueryResolver
import com.example.tenants.google.GoogleGroupSimulationResolver
import com.example.tenants.core.DashboardSummaryResolver
import com.example.tenants.google.RegisterGoogleGroupResolver
import com.example.services.*
import com.example.sync.GoogleGroupSyncExecutor
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.*
import viaduct.service.SchemaScopeInfo
import viaduct.service.ViaductBuilder
import viaduct.service.api.SchemaId
import viaduct.service.api.ExecutionInput as ViaductExecutionInput
import viaduct.service.api.spi.CodeInjector
import viaduct.service.api.spi.SharedTenantModuleInjectorFactory
import javax.inject.Provider

/** Run the generated Google schema/resolvers/checkers with mocked persistence and provider. */
class GoogleTenantIntegrationTest : FunSpec({
    val client = mockk<AuthenticatedSupabaseClient>()
    val service = mockk<ViaAccessService>()
    val authorization = mockk<ViaAccessAuthorizationService>()
    val executor = mockk<GoogleGroupSyncExecutor>()
    every { executor.simulation } returns true
    val id = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    val asset = ExternalGroupEntity(id, group_type = "GOOGLE_GROUP", tenant_name = "google",
        external_id = "example.com/provider-id", name = "Engineering Docs", created_at = "2026-10-12T00:00:00Z")
    coEvery { service.getGoogleGroups(client) } returns listOf(asset to GoogleOrgGroupEntity(id, "example.com", "provider-id", "engineering@example.com"))
    coEvery { service.getGoogleOrgMembershipsByGroup(client, id) } returns emptyList()
    coEvery { client.getLatestSyncJobForExternalGroup(id) } returns null
    val resolvers: Map<Class<*>, Any> = mapOf(
        DashboardSummaryResolver::class.java to DashboardSummaryResolver(),
        GoogleGroupsQueryResolver::class.java to GoogleGroupsQueryResolver(service),
        GoogleGroupSimulationResolver::class.java to GoogleGroupSimulationResolver(executor),
        GoogleGroupMembershipsResolver::class.java to GoogleGroupMembershipsResolver(service),
        GoogleGroupLatestSyncJobResolver::class.java to GoogleGroupLatestSyncJobResolver(),
        RegisterGoogleGroupResolver::class.java to RegisterGoogleGroupResolver(service, authorization, executor),
    )
    val injector = object : CodeInjector {
        override fun <T : Any?> getProvider(clazz: Class<T>): Provider<T> = Provider { clazz.cast(resolvers.getValue(clazz)) }
    }
    val viaduct = ViaductBuilder()
        .withTenantModuleInjectorFactory(SharedTenantModuleInjectorFactory(injector))
        .withScopedSchemas(listOf(SchemaScopeInfo.Scoped("google", setOf("default", "google", "public"))))
        .withCheckerExecutorFactoryCreator { TenantAccessCheckerExecutorFactory(service) }
        .build()
    val context = RequestContext(GraphQLRequestContext("viewer", "test-token"), client)

    suspend fun execute(query: String) = viaduct.execute(
        ViaductExecutionInput.create(operationText = query, requestContext = context),
        SchemaId.Scoped("google", setOf("default", "google", "public")),
    ).toSpecification()

    test("Google group registration connects the provider before any internal mapping exists") {
        coEvery { client.getGroups() } returns emptyList()
        coEvery { client.getGroupMembersForGroups(emptyList()) } returns emptyList()
        coEvery { client.getPolicySummaryForGroups(emptyList()) } returns emptyMap()
        coEvery { client.getExternalGroups() } returns listOf(asset, asset.copy(databaseId = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb", group_type = "GOOGLE_ORG"))
        val result = execute("query { dashboardSummary { connectedProviders connectedProviderCount externalGroupCount mappedRelationshipCount syncHealth } }")
        result["errors"] shouldBe null
        val summary = (result["data"] as Map<*, *>)["dashboardSummary"] as Map<*, *>
        summary["connectedProviders"] shouldBe listOf("google")
        summary["connectedProviderCount"] shouldBe 1
        summary["externalGroupCount"] shouldBe 2
        summary["mappedRelationshipCount"] shouldBe 0
        summary["syncHealth"] shouldBe "unknown"
    }

    test("Google tenant viewer can query registered groups through the scoped schema") {
        coEvery { client.userHasTenantAccess("viewer", "google") } returns true
        val result = execute("query { googleGroups { name email providerGroupId memberships { id } latestSyncJob { id } } }")
        result["errors"] shouldBe null
        val data = result["data"] as Map<*, *>
        val group = (data["googleGroups"] as List<*>).single() as Map<*, *>
        group["email"] shouldBe "engineering@example.com"
        group["providerGroupId"] shouldBe "provider-id"
        group["memberships"] shouldBe emptyList<Any>()
    }

    test("Google scoped schema reports simulation mode to the UI") {
        val result = execute("query { googleGroupSimulation }")
        result["errors"] shouldBe null
        (result["data"] as Map<*, *>)["googleGroupSimulation"] shouldBe true
    }

    test("Google types deny users without tenant access") {
        coEvery { client.userHasTenantAccess("viewer", "google") } returns false
        execute("query { googleGroups { name } }")["errors"] shouldNotBe null
    }

    test("registration requires Google editor permission before any provider operation") {
        coEvery { authorization.requireTenantPermission(client, "viewer", "google", TenantPermission.EDITOR) } throws
            IllegalStateException("Insufficient permission on tenant 'google': requires EDITOR")
        val result = execute("""mutation { registerGoogleGroup(input: {domain: "example.com", email: "engineering@example.com"}) { userErrors { message } } }""")
        val payload = (result["data"] as Map<*, *>)["registerGoogleGroup"] as Map<*, *>
        (payload["userErrors"] as List<*>).size shouldBe 1
        verify(exactly = 0) { executor.lookupGroup(any(), any()) }
    }
})
