package com.example.config

import com.example.AuthenticatedSupabaseClient
import com.example.DatabaseConfig
import com.example.SmtpMailer
import com.example.SupabaseService
import com.example.resolvers.*
import com.example.tenants.core.*
import com.example.tenants.github.*
import com.example.tenants.asana.*
import com.example.tenants.discord.*
import com.example.tenants.google.*
import com.example.tenants.buffer.*
import com.example.services.AccessRequestService
import com.example.services.AuthService
import com.example.services.GroupService
import com.example.services.ImportRequestService
import com.example.services.PostgresAuthorizationService
import com.example.services.UserService
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.AsanaWorkspaceClient
import com.example.sync.BufferClient
import com.example.sync.DiscordClient
import com.example.sync.GitHubOrgClient
import com.example.sync.GitHubSyncExecutor
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.DbRequestHeaders
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

/**
 * Koin module for dependency injection configuration.
 *
 * This module is used standalone (not as a Ktor plugin) so that singletons
 * can survive CRaC checkpoint/restore independently of the server.
 * Request-scoped context creation is handled directly by the auth plugin.
 */
fun appModule(supabaseUrl: String, supabaseKey: String, dbUrl: String? = null) = module {
    // The invoker-rights RPC applies the complete trusted schema set before pg_graphql runs.
    // PostgREST establishes the JWT role/claims; RLS and grants continue to authorize each row.
    val resolvedDbUrl = dbUrl ?: "$supabaseUrl/rest/v1/rpc/gateloom_graphql"
    // HTTP client (singleton) - shared across all requests for connection pooling
    single {
        HttpClient(CIO) {
            install(HttpTimeout) {
                requestTimeoutMillis = 60_000  // 60 seconds for Supabase requests
                connectTimeoutMillis = 60_000
                socketTimeoutMillis = 60_000
            }
        }
    }

    // Database (lazy DataSource — credentials read after CRaC restore)
    single { DatabaseConfig() }

    // Core services (singletons)
    single { SupabaseService(supabaseUrl, supabaseKey, get()) }
    // Service-role client — factory so serviceRoleKey is read at request time (CRaC-safe)
    factory<AuthenticatedSupabaseClient?> { get<SupabaseService>().createServiceClient(get()) }
    single { SmtpMailer }
    singleOf(::AuthService)
    singleOf(::UserService)
    singleOf(::GroupService)
    singleOf(::ViaAccessService)
    singleOf(::AccessRequestService)
    singleOf(::ImportRequestService)
    single {
        DbClient(
            httpClient = get(),
            endpoint = resolvedDbUrl,
            requestHeaders = DbRequestHeaders { ctx ->
                mapOf(
                    "Authorization" to "Bearer ${ctx.graphQLContext.accessToken}",
                    "apikey" to supabaseKey,
                )
            },
        )
    }
    single<ViaAccessAuthorizationService> { PostgresAuthorizationService() }
    // These are factories (not singletons) so that env vars are read at request
    // time rather than at Koin init. This keeps CRaC checkpoints clean — no
    // runtime credentials are frozen into the snapshot image.
    factory<GitHubSyncExecutor?> { GitHubSyncExecutor.fromEnv() }
    factory<AsanaWorkspaceClient?> { AsanaWorkspaceClient.fromEnv(get()) }
    factory<DiscordClient?> { DiscordClient.fromEnv(get()) }
    factory<BufferClient?> { BufferClient.fromEnv(get()) }

    // Resolvers - Auth (public, no authentication required)
    singleOf(::SignInResolver)
    singleOf(::SignUpResolver)
    singleOf(::RefreshTokenResolver)
    singleOf(::SupabaseConfigResolver)

    // Resolvers - Buffer
    factoryOf(::BufferProfilesQueryResolver)
    factoryOf(::BufferPendingPostsQueryResolver)
    factoryOf(::BufferSentPostsQueryResolver)

    // Resolvers - Admin
    singleOf(::PingQueryResolver)
    singleOf(::SetUserAdminResolver)
    singleOf(::UsersQueryResolver)
    singleOf(::SearchUsersQueryResolver)
    singleOf(::DeleteUserResolver)
    singleOf(::ImpersonateUserResolver)

    // Resolvers - Group Queries
    singleOf(::GroupsQueryResolver)
    singleOf(::GroupQueryResolver)
    singleOf(::MyGroupsQueryResolver)
    singleOf(::MyPersonQueryResolver)
    singleOf(::GroupMembersConnectionResolver)
    singleOf(::GroupExternalAccessesConnectionResolver)
    singleOf(::DashboardSummaryResolver)

    // Selective Node resolvers for every locally persisted GraphQL type.
    singleOf(::AccessRequestNodeResolver)
    singleOf(::ExternalGroupNodeResolver)
    singleOf(::ExternalGroupAccessNodeResolver)
    singleOf(::ExternalIdentityNodeResolver)
    singleOf(::GroupNodeResolver)
    singleOf(::GroupMemberNodeResolver)
    singleOf(::ImportRequestNodeResolver)
    singleOf(::OnboardingRequestNodeResolver)
    singleOf(::PersonNodeResolver)
    singleOf(::SyncJobNodeResolver)
    singleOf(::TenantAssetNodeResolver)
    singleOf(::TenantAssetPolicyNodeResolver)

    // Resolvers - Group Mutations
    singleOf(::CreateGroupResolver)
    singleOf(::UpdateGroupResolver)
    singleOf(::AddGroupMemberResolver)
    singleOf(::RemoveGroupMemberResolver)
    singleOf(::ArchiveGroupResolver)
    singleOf(::ClearGroupResolver)
    singleOf(::DeleteGroupResolver)

    // Resolvers - TenantAsset (default tenant)
    singleOf(::TenantAssetsQueryResolver)
    singleOf(::TenantAssetQueryResolver)
    singleOf(::GrantTenantAccessResolver)
    singleOf(::RevokeTenantAccessResolver)
    singleOf(::GrantGroupAccessResolver)

    singleOf(::AssetsByTenantResolver)

    // Resolvers - SyncJob / Person / ExternalIdentity (default tenant)
    singleOf(::SyncJobQueryResolver)
    singleOf(::MyExternalIdentitiesResolver)
    singleOf(::PersonsQueryResolver)
    singleOf(::ExternalIdentitiesQueryResolver)
    singleOf(::MergePersonsResolver)

    // Platform implementations (shared by multiple resolvers in each tenant)
    singleOf(::GitHubTeamPlatform)
    singleOf(::GitHubOrgPlatform)
    singleOf(::DiscordPlatform)
    singleOf(::DiscordServerRolePlatform)
    singleOf(::GooglePlatform)
    singleOf(::AsanaPlatform)

    // Resolvers - GitHub tenant
    singleOf(::GitHubOrgGroupsQueryResolver)
    singleOf(::RegisterGitHubOrgResolver)
    singleOf(::GitHubOrgMembershipsResolver)
    singleOf(::CreateGitHubOrgMembershipResolver)
    singleOf(::DeleteGitHubOrgMembershipResolver)
    singleOf(::GitHubTeamAssetsQueryResolver)
    factory { SearchProviderUsersQueryResolver(GitHubOrgClient.fromEnv(get())) }
    factory { RegisterGitHubTeamResolver(get(), get(), GitHubOrgClient.fromEnv(get())) }
    factory { DirectImportTeamResolver(get(), get(), get(), GitHubOrgClient.fromEnv(get())) }
    singleOf(::GitHubTeamPoliciesResolver)
    singleOf(::GitHubTeamProviderUsersResolver)
    singleOf(::CreateGitHubTeamPolicyResolver)
    singleOf(::DeleteGitHubTeamPolicyResolver)
    factory { OrgTeamsQueryResolver(GitHubOrgClient.fromEnv(get()), get()) }
    factory { AvailableGitHubOrgsQueryResolver(GitHubOrgClient.fromEnv(get()), get()) }
    singleOf(::SetExternalIdentityResolver)
    factory { ImportProviderIdentitiesResolver(GitHubOrgClient.fromEnv(get()), get(), get()) }
    factory { ImportGitHubTeamResolver(GitHubOrgClient.fromEnv(get()), get(), get(), get()) }
    singleOf(::PreviewAssetSyncResolver)
    singleOf(::ImportAssetResolver)
    singleOf(::SyncAssetResolver)

    // Resolvers - Asana tenant
    singleOf(::AsanaProjectAssetsQueryResolver)
    singleOf(::AsanaProjectAssetQueryResolver)
    singleOf(::SearchAsanaUsersQueryResolver)
    singleOf(::RegisterAsanaProjectResolver)
    singleOf(::AsanaProjectPoliciesResolver)
    singleOf(::AsanaProjectProviderUsersResolver)
    singleOf(::CreateAsanaProjectPolicyResolver)
    singleOf(::DeleteAsanaProjectPolicyResolver)
    singleOf(::SetAsanaIdentityResolver)
    singleOf(::ImportAsanaIdentitiesResolver)
    singleOf(::PreviewAsanaAssetSyncResolver)
    singleOf(::ImportAsanaAssetResolver)
    singleOf(::SyncAsanaAssetResolver)

    // Resolvers - Phase 4: Access requests
    singleOf(::RequestableAssetsResolver)
    singleOf(::PendingAccessRequestsResolver)
    singleOf(::RequestGroupAccessResolver)
    singleOf(::ApproveAccessRequestResolver)
    singleOf(::RejectAccessRequestResolver)
    singleOf(::CancelAccessRequestResolver)
    singleOf(::SetAssetRequestableResolver)

    // Resolvers - Tenant permission check & import requests
    singleOf(::HasTenantPermissionResolver)
    singleOf(::PendingImportRequestsResolver)
    singleOf(::SubmitImportRequestResolver)
    singleOf(::ApproveImportRequestResolver)
    singleOf(::RejectImportRequestResolver)

    // Resolvers - Person management
    singleOf(::CreatePersonResolver)
    singleOf(::UpdatePersonResolver)
    singleOf(::DeletePersonResolver)
    singleOf(::SetIdentityResolver)
    singleOf(::RemoveExternalIdentityResolver)
    singleOf(::PersonExternalIdentitiesResolver)

    // Resolvers - Discord tenant
    // These are factories (not singletons) because they inject DiscordClient? which
    // is itself a factory — singletons would freeze a null client from checkpoint time.
    factoryOf(::DiscordServersQueryResolver)
    factoryOf(::DiscordGuildsQueryResolver)
    factoryOf(::DiscordServerMembershipsResolver)
    factoryOf(::DiscordServerRolesQueryResolver)
    factoryOf(::DiscordRolesForServerQueryResolver)
    factoryOf(::DiscordServerRoleMembershipsResolver)
    factoryOf(::RegisterDiscordServerResolver)
    factoryOf(::RegisterDiscordServerRoleResolver)
    factoryOf(::UnregisterDiscordServerRoleResolver)
    factoryOf(::CreateDiscordServerMembershipResolver)
    factoryOf(::DeleteDiscordServerMembershipResolver)
    factoryOf(::CreateDiscordServerRoleMembershipResolver)
    factoryOf(::DeleteDiscordServerRoleMembershipResolver)
    factoryOf(::SyncDiscordServerResolver)

    // Resolvers - Google tenant
    factory { com.example.sync.GoogleGroupSyncExecutor.fromEnv() }
    factoryOf(::GoogleGroupSimulationResolver)
    singleOf(::GoogleGroupsQueryResolver)
    singleOf(::GoogleGroupMembershipsResolver)
    singleOf(::GoogleGroupLatestSyncJobResolver)
    factoryOf(::RegisterGoogleGroupResolver)
    singleOf(::CreateGoogleGroupMembershipResolver)
    singleOf(::DeleteGoogleGroupMembershipResolver)
    singleOf(::SyncGoogleGroupResolver)
    singleOf(::GoogleWorkspacesQueryResolver)
    singleOf(::GoogleDomainsQueryResolver)
    singleOf(::GoogleWorkspaceMembershipsResolver)
    singleOf(::RegisterGoogleWorkspaceResolver)
    singleOf(::CreateGoogleWorkspaceMembershipResolver)
    singleOf(::DeleteGoogleWorkspaceMembershipResolver)
    singleOf(::SyncGoogleWorkspaceResolver)

    // Resolvers - Admin tenant
    singleOf(::GroupPoliciesQueryResolver)
    singleOf(::AllAssetsQueryResolver)
    singleOf(::ReconcileToExistingUserResolver)
    singleOf(::ReconcileToNewUserResolver)

    // Resolvers - Onboarding flow
    // These are factories because they inject AuthenticatedSupabaseClient? which is itself
    // a factory (reads SUPABASE_SERVICE_ROLE_KEY at request time — CRaC-safe).
    factoryOf(::InviteUserResolver)
    factoryOf(::SubmitOnboardingIdentitiesResolver)
    factoryOf(::PendingOnboardingRequestsResolver)
    factoryOf(::MyOnboardingRequestResolver)
    factoryOf(::ApproveOnboardingRequestResolver)
    factoryOf(::RejectOnboardingRequestResolver)
}
