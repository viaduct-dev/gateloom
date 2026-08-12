package com.example.resolvers

import com.example.resolvers.resolverbases.NodeResolvers
import com.example.subtree.SubtreeClient
import com.example.subtree.fetchByUuid
import viaduct.api.grts.AccessRequest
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
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.AccessRequest() {
    override suspend fun resolve(ctx: Context): AccessRequest =
        subtreeClient.fetchByUuid(
            ctx,
            "accessRequestCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class ExternalGroupNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.ExternalGroup() {
    override suspend fun resolve(ctx: Context): ExternalGroup =
        subtreeClient.fetchByUuid(
            ctx,
            "externalGroupCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class ExternalGroupAccessNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.ExternalGroupAccess() {
    override suspend fun resolve(ctx: Context): ExternalGroupAccess =
        subtreeClient.fetchByUuid(
            ctx,
            "externalGroupAccessCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class ExternalIdentityNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.ExternalIdentity() {
    override suspend fun resolve(ctx: Context): ExternalIdentity =
        subtreeClient.fetchByUuid(
            ctx,
            "externalIdentityCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class GroupNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.Group() {
    override suspend fun resolve(ctx: Context): Group =
        subtreeClient.fetchByUuid(
            ctx,
            "groupCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class GroupMemberNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.GroupMember() {
    override suspend fun resolve(ctx: Context): GroupMember =
        subtreeClient.fetchByUuid(
            ctx,
            "groupMemberCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class ImportRequestNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.ImportRequest() {
    override suspend fun resolve(ctx: Context): ImportRequest =
        subtreeClient.fetchByUuid(
            ctx,
            "importRequestCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class OnboardingRequestNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.OnboardingRequest() {
    override suspend fun resolve(ctx: Context): OnboardingRequest =
        subtreeClient.fetchByUuid(
            ctx,
            "onboardingRequestCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class PersonNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.Person() {
    override suspend fun resolve(ctx: Context): Person =
        subtreeClient.fetchByUuid(
            ctx,
            "personCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class SyncJobNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.SyncJob() {
    override suspend fun resolve(ctx: Context): SyncJob =
        subtreeClient.fetchByUuid(
            ctx,
            "syncJobCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class TenantAssetNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.TenantAsset() {
    override suspend fun resolve(ctx: Context): TenantAsset =
        subtreeClient.fetchByUuid(
            ctx,
            "tenantAssetCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}

@Resolver
class TenantAssetPolicyNodeResolver(
    private val subtreeClient: SubtreeClient,
) : NodeResolvers.TenantAssetPolicy() {
    override suspend fun resolve(ctx: Context): TenantAssetPolicy =
        subtreeClient.fetchByUuid(
            ctx,
            "tenantAssetPolicyCollection",
            ctx.id.internalID,
            ctx.ownedSelections(),
            ctx.selections(),
        )
}
