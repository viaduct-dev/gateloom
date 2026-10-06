package com.example.resolvers


import com.example.resolvers.resolverbases.NodeResolvers
import dev.viaduct.persistence.runtime.db.DbClient
import viaduct.api.FieldValue
import viaduct.api.grts.AccessRequest
import viaduct.api.grts.DiscordServerRoleGroup
import viaduct.api.grts.ExternalGroup
import viaduct.api.grts.ExternalGroupAccess
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.Group
import viaduct.api.grts.GroupMember
import viaduct.api.grts.ImportRequest
import viaduct.api.grts.OnboardingRequest
import viaduct.api.grts.Person
import viaduct.api.grts.SyncJob
import viaduct.api.grts.TenantAsset
import viaduct.api.grts.TenantAssetPolicy
import viaduct.api.resolver.Resolver

@Resolver
class AccessRequestNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.AccessRequest() {
    override suspend fun resolve(ctx: Context): AccessRequest =
        dbClient.fetchByInternalId(
            ctx,
            "accessRequestCollection",
            ctx.id.internalID,
        )
}

@Resolver
class DiscordServerRoleGroupNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.DiscordServerRoleGroup() {
    override suspend fun resolve(ctx: Context): DiscordServerRoleGroup =
        dbClient.fetchByInternalId(
            ctx,
            "discordServerRoleGroupCollection",
            ctx.id.internalID,
        )
}

@Resolver
class ExternalGroupNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.ExternalGroup() {
    override suspend fun resolve(ctx: Context): ExternalGroup =
        dbClient.fetchByInternalId(
            ctx,
            "externalGroupCollection",
            ctx.id.internalID,
        )
}

@Resolver
class ExternalGroupAccessNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.ExternalGroupAccess() {
    override suspend fun resolve(ctx: Context): ExternalGroupAccess =
        dbClient.fetchByInternalId(
            ctx,
            "externalGroupAccessCollection",
            ctx.id.internalID,
        )
}

@Resolver
class ExternalIdentityNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.ExternalIdentity() {
    override suspend fun resolve(ctx: Context): ExternalIdentity =
        dbClient.fetchByInternalId(
            ctx,
            "externalIdentityCollection",
            ctx.id.internalID,
        )
}

@Resolver
class GroupNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.Group() {
    override suspend fun batchResolve(contexts: List<Context>): Map<Context, FieldValue<Group>> =
        dbClient.fetchByInternalIdsResult(contexts, "groupCollection")
}

@Resolver
class GroupMemberNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.GroupMember() {
    override suspend fun resolve(ctx: Context): GroupMember =
        dbClient.fetchByInternalId(
            ctx,
            "groupMemberCollection",
            ctx.id.internalID,
        )
}

@Resolver
class ImportRequestNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.ImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest =
        dbClient.fetchByInternalId(
            ctx,
            "importRequestCollection",
            ctx.id.internalID,
        )
}

@Resolver
class OnboardingRequestNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.OnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest =
        dbClient.fetchByInternalId(
            ctx,
            "onboardingRequestCollection",
            ctx.id.internalID,
        )
}

@Resolver
class PersonNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.Person() {
    override suspend fun resolve(ctx: Context): Person =
        dbClient.fetchByInternalId(
            ctx,
            "personCollection",
            ctx.id.internalID,
        )
}

@Resolver
class SyncJobNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.SyncJob() {
    override suspend fun resolve(ctx: Context): SyncJob =
        dbClient.fetchByInternalId(
            ctx,
            "syncJobCollection",
            ctx.id.internalID,
        )
}

@Resolver
class TenantAssetNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.TenantAsset() {
    override suspend fun resolve(ctx: Context): TenantAsset =
        dbClient.fetchByInternalId(
            ctx,
            "tenantAssetCollection",
            ctx.id.internalID,
        )
}

@Resolver
class TenantAssetPolicyNodeResolver(
    private val dbClient: DbClient,
) : NodeResolvers.TenantAssetPolicy() {
    override suspend fun resolve(ctx: Context): TenantAssetPolicy =
        dbClient.fetchByInternalId(
            ctx,
            "tenantAssetPolicyCollection",
            ctx.id.internalID,
        )
}
