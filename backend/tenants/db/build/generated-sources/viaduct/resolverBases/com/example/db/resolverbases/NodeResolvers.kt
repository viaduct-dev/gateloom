package com.example.db.resolverbases

import viaduct.api.FieldValue
import viaduct.apiannotations.ExperimentalApi
import viaduct.apiannotations.InternalApi
import viaduct.api.internal.InternalContext
import viaduct.api.NodeResolverBase
import viaduct.api.internal.NodeResolverFor
import viaduct.api.select.SelectionSet

@OptIn(InternalApi::class, ExperimentalApi::class)
object NodeResolvers {
    @NodeResolverFor(typeName = "AccessRequest", isSelective = true, isBatching = false)
    abstract class AccessRequest : viaduct.api.ResolverBase<viaduct.api.grts.AccessRequest>, NodeResolverBase<viaduct.api.grts.AccessRequest>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.AccessRequest

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.AccessRequest>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.AccessRequest>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.AccessRequest> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.AccessRequest> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.AccessRequest> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "DiscordServerRoleGroup", isSelective = true, isBatching = false)
    abstract class DiscordServerRoleGroup : viaduct.api.ResolverBase<viaduct.api.grts.DiscordServerRoleGroup>, NodeResolverBase<viaduct.api.grts.DiscordServerRoleGroup>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.DiscordServerRoleGroup

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.DiscordServerRoleGroup>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.DiscordServerRoleGroup>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.DiscordServerRoleGroup> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.DiscordServerRoleGroup> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.DiscordServerRoleGroup> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "ExternalGroup", isSelective = true, isBatching = false)
    abstract class ExternalGroup : viaduct.api.ResolverBase<viaduct.api.grts.ExternalGroup>, NodeResolverBase<viaduct.api.grts.ExternalGroup>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ExternalGroup

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalGroup>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalGroup>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalGroup> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.ExternalGroup> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalGroup> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "ExternalGroupAccess", isSelective = true, isBatching = false)
    abstract class ExternalGroupAccess : viaduct.api.ResolverBase<viaduct.api.grts.ExternalGroupAccess>, NodeResolverBase<viaduct.api.grts.ExternalGroupAccess>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ExternalGroupAccess

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalGroupAccess>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalGroupAccess>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalGroupAccess> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.ExternalGroupAccess> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalGroupAccess> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "ExternalIdentity", isSelective = true, isBatching = false)
    abstract class ExternalIdentity : viaduct.api.ResolverBase<viaduct.api.grts.ExternalIdentity>, NodeResolverBase<viaduct.api.grts.ExternalIdentity>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ExternalIdentity

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalIdentity>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalIdentity>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ExternalIdentity> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.ExternalIdentity> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentity> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "Group", isSelective = true, isBatching = true)
    abstract class Group : viaduct.api.ResolverBase<viaduct.api.grts.Group>, NodeResolverBase<viaduct.api.grts.Group>, viaduct.api.internal.BaseBatchedNodeResolver {
        abstract suspend fun batchResolve(contexts: List<Context>): Map<Context, FieldValue<viaduct.api.grts.Group>>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeBatchResolver(
            contexts: List<viaduct.api.context.NodeExecutionContext<*>>
        ): Map<viaduct.api.context.NodeExecutionContext<*>, FieldValue<viaduct.api.grts.Group>> {
            val wrappedContexts = contexts.map {
                Context(it as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.Group>)
            }
            return batchResolve(wrappedContexts).mapKeys { it.key.inner }
        }

        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.Group>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.Group> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.Group> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.Group> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "GroupMember", isSelective = true, isBatching = false)
    abstract class GroupMember : viaduct.api.ResolverBase<viaduct.api.grts.GroupMember>, NodeResolverBase<viaduct.api.grts.GroupMember>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.GroupMember

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.GroupMember>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.GroupMember>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.GroupMember> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.GroupMember> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupMember> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "ImportRequest", isSelective = true, isBatching = false)
    abstract class ImportRequest : viaduct.api.ResolverBase<viaduct.api.grts.ImportRequest>, NodeResolverBase<viaduct.api.grts.ImportRequest>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ImportRequest

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ImportRequest>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ImportRequest>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.ImportRequest> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.ImportRequest> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ImportRequest> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "OnboardingRequest", isSelective = true, isBatching = false)
    abstract class OnboardingRequest : viaduct.api.ResolverBase<viaduct.api.grts.OnboardingRequest>, NodeResolverBase<viaduct.api.grts.OnboardingRequest>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.OnboardingRequest

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.OnboardingRequest>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.OnboardingRequest>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.OnboardingRequest> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.OnboardingRequest> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.OnboardingRequest> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "Person", isSelective = true, isBatching = false)
    abstract class Person : viaduct.api.ResolverBase<viaduct.api.grts.Person>, NodeResolverBase<viaduct.api.grts.Person>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.Person

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.Person>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.Person>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.Person> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.Person> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.Person> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "SyncJob", isSelective = true, isBatching = false)
    abstract class SyncJob : viaduct.api.ResolverBase<viaduct.api.grts.SyncJob>, NodeResolverBase<viaduct.api.grts.SyncJob>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.SyncJob

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.SyncJob>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.SyncJob>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.SyncJob> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.SyncJob> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.SyncJob> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "TenantAsset", isSelective = true, isBatching = false)
    abstract class TenantAsset : viaduct.api.ResolverBase<viaduct.api.grts.TenantAsset>, NodeResolverBase<viaduct.api.grts.TenantAsset>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.TenantAsset

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.TenantAsset>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.TenantAsset>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.TenantAsset> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.TenantAsset> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.TenantAsset> =
                inner.ownedSelections()
        }
    }
    @NodeResolverFor(typeName = "TenantAssetPolicy", isSelective = true, isBatching = false)
    abstract class TenantAssetPolicy : viaduct.api.ResolverBase<viaduct.api.grts.TenantAssetPolicy>, NodeResolverBase<viaduct.api.grts.TenantAssetPolicy>, viaduct.api.internal.BaseUnbatchedNodeResolver {
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.TenantAssetPolicy

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeNodeResolver(
            context: viaduct.api.context.NodeExecutionContext<*>
        ): Any? = resolve(
            Context(context as viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.TenantAssetPolicy>)
        )
        class Context(
            @InternalApi internal val inner: viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.TenantAssetPolicy>
        ) : viaduct.api.context.SelectiveNodeExecutionContext<viaduct.api.grts.TenantAssetPolicy> by inner, InternalContext by (inner as InternalContext) {
            override fun selections(): SelectionSet<viaduct.api.grts.TenantAssetPolicy> = inner.selections()

            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.TenantAssetPolicy> =
                inner.ownedSelections()
        }
    }
}