package com.example.tenants.google

import com.example.resolvers.*

import com.example.buildUserError
import com.example.db.syncJobRef
import com.example.tenants.google.resolverbases.GoogleGroupResolvers
import com.example.tenants.google.resolverbases.MutationResolvers
import com.example.tenants.google.resolverbases.QueryResolvers
import com.example.services.ExternalGroupEntity
import com.example.services.GoogleOrgGroupEntity
import com.example.services.GoogleOrgMembershipEntity
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.GoogleGroupSyncExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.*
import viaduct.api.resolver.Resolver

internal fun GoogleOrgGroupEntity.toGoogleGroup(ctx: ExecutionContext, group: ExternalGroupEntity): GoogleGroup =
    GoogleGroup.Builder(ctx).id(ctx.globalIDFor(GoogleGroup.Reflection, group.id))
        .name(group.name).domain(domain).email(requireNotNull(email))
        .providerGroupId(requireNotNull(provider_group_id)).createdAt(group.created_at).build()

internal fun GoogleOrgMembershipEntity.toGoogleGroupMembership(ctx: ExecutionContext): GoogleGroupMembership =
    GoogleGroupMembership.Builder(ctx).id(ctx.globalIDFor(GoogleGroupMembership.Reflection, id))
        .groupId(group_id).externalGroupId(external_group_id)
        .syncStatus(PolicySyncStatus.valueOf(sync_status)).build()

@Resolver
class GoogleGroupSimulationResolver(private val executor: GoogleGroupSyncExecutor) : QueryResolvers.GoogleGroupSimulation() {
    override suspend fun resolve(ctx: Context): Boolean = executor.simulation
}

@Resolver
class GoogleGroupsQueryResolver(private val service: ViaAccessService) : QueryResolvers.GoogleGroups() {
    override suspend fun resolve(ctx: Context): List<GoogleGroup> =
        service.getGoogleGroups(ctx.authenticatedClient).map { (group, detail) -> detail.toGoogleGroup(ctx, group) }
}

@Resolver(objectValueFragment = "fragment _ on GoogleGroup { id }")
class GoogleGroupMembershipsResolver(private val service: ViaAccessService) : GoogleGroupResolvers.Memberships() {
    override suspend fun resolve(ctx: Context): List<GoogleGroupMembership> =
        service.getGoogleOrgMembershipsByGroup(ctx.authenticatedClient, ctx.getObjectValue().getIdOrThrow().internalID)
            .map { it.toGoogleGroupMembership(ctx) }
}

@Resolver(objectValueFragment = "fragment _ on GoogleGroup { id }")
class GoogleGroupLatestSyncJobResolver : GoogleGroupResolvers.LatestSyncJob() {
    override suspend fun resolve(ctx: Context): SyncJob? =
        ctx.authenticatedClient.getLatestSyncJobForExternalGroup(ctx.getObjectValue().getIdOrThrow().internalID)
            ?.let { ctx.syncJobRef(it.id) }
}

@Resolver
class RegisterGoogleGroupResolver(
    private val service: ViaAccessService,
    private val authorization: ViaAccessAuthorizationService,
    private val executor: GoogleGroupSyncExecutor,
) : MutationResolvers.RegisterGoogleGroup() {
    override suspend fun resolve(ctx: Context): RegisterGoogleGroupPayload {
        var group: GoogleGroup? = null
        val errors = mutableListOf<UserError>()
        try {
            ctx.requireTenantPermission(authorization, "google", TenantPermission.EDITOR)
            val input = ctx.arguments.input
            val domain = input.domain.trim().lowercase()
            val existing = withContext(Dispatchers.IO) { executor.lookupGroup(domain, input.email) }
            val (asset, detail) = service.registerGoogleGroup(ctx.authenticatedClient, domain, existing.id(), existing.email(), existing.name())
            group = detail.toGoogleGroup(ctx, asset)
        } catch (e: Exception) {
            errors += ctx.buildUserError(e)
        }
        return RegisterGoogleGroupPayload.Builder(ctx).userErrors(errors).googleGroup(group).build()
    }
}

@Resolver
class CreateGoogleGroupMembershipResolver(private val authorization: ViaAccessAuthorizationService) : MutationResolvers.CreateGoogleGroupMembership() {
    override suspend fun resolve(ctx: Context): CreateGoogleGroupMembershipPayload {
        var membership: GoogleGroupMembership? = null
        val errors = mutableListOf<UserError>()
        try {
            ctx.requireTenantPermission(authorization, "google", TenantPermission.EDITOR)
            val input = ctx.arguments.input
            val assetId = input.externalGroupId.internalID
            val entity = ctx.authenticatedClient.createGoogleGroupMembership(assetId, input.groupId.internalID)
            membership = entity.toGoogleGroupMembership(ctx)
        } catch (e: Exception) {
            errors += ctx.buildUserError(e)
        }
        return CreateGoogleGroupMembershipPayload.Builder(ctx).userErrors(errors).googleGroupMembership(membership).build()
    }
}

@Resolver
class DeleteGoogleGroupMembershipResolver(private val authorization: ViaAccessAuthorizationService) : MutationResolvers.DeleteGoogleGroupMembership() {
    override suspend fun resolve(ctx: Context): VoidPayload {
        val errors = mutableListOf<UserError>()
        try {
            ctx.requireTenantPermission(authorization, "google", TenantPermission.EDITOR)
            val id = ctx.arguments.input.membershipId.internalID
            ctx.authenticatedClient.deleteGoogleGroupMembership(id)
        } catch (e: Exception) {
            errors += ctx.buildUserError(e)
        }
        return VoidPayload.Builder(ctx).userErrors(errors).build()
    }
}

@Resolver
class SyncGoogleGroupResolver(private val authorization: ViaAccessAuthorizationService) : MutationResolvers.SyncGoogleGroup() {
    override suspend fun resolve(ctx: Context): SyncJobPayload {
        var job: SyncJob? = null
        val errors = mutableListOf<UserError>()
        try {
            ctx.requireTenantPermission(authorization, "google", TenantPermission.EDITOR)
            val target = ctx.authenticatedClient.getExternalGroupById(ctx.arguments.externalGroupId.internalID)
            require(target?.group_type == "GOOGLE_GROUP" && target.tenant_name == "google") { "Google Group not found" }
            val action = if (ctx.arguments.preview) "PREVIEW_ASSET" else "RECONCILE_ASSET"
            val entity = ctx.authenticatedClient.createSyncJob(target.id, "GOOGLE_GROUP", "google", action)
            job = ctx.syncJobRef(entity.id)
        } catch (e: Exception) {
            errors += ctx.buildUserError(e)
        }
        return SyncJobPayload.Builder(ctx).userErrors(errors).syncJob(job).build()
    }
}
