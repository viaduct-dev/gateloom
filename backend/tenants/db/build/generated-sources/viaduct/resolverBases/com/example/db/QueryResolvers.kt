package com.example.db.resolverbases

import graphql.schema.GraphQLSchema
import viaduct.apiannotations.ExperimentalApi
import viaduct.apiannotations.InternalApi
import viaduct.api.context.FieldExecutionContext
import viaduct.api.internal.InternalContext
import viaduct.api.internal.ResolverFor
import viaduct.api.types.Arguments.NoArguments
import viaduct.api.types.CompositeOutput
import viaduct.api.FieldValue

@OptIn(InternalApi::class, ExperimentalApi::class)
object QueryResolvers {
    @ResolverFor(typeName = "Query", fieldName = "groups", isSelective = true, isBatching = false)
    abstract class Groups : viaduct.api.ResolverBase<viaduct.api.grts.GroupCollection>, viaduct.api.ConnectionResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Groups_Arguments, viaduct.api.grts.GroupCollection>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Groups_Arguments, viaduct.api.grts.GroupCollection>
        ) : viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Groups_Arguments, viaduct.api.grts.GroupCollection> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.GroupCollection>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.GroupCollection>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupCollection> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.GroupCollection>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupCollection> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.GroupCollection>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.GroupCollection

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Groups_Arguments, viaduct.api.grts.GroupCollection>))
    }
    @ResolverFor(typeName = "Query", fieldName = "group", isSelective = true, isBatching = false)
    abstract class Group : viaduct.api.ResolverBase<viaduct.api.grts.Group?>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Group_Arguments, viaduct.api.grts.Group?>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Group_Arguments, viaduct.api.grts.Group>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Group_Arguments, viaduct.api.grts.Group> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.Group>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.Group>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.Group> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.Group>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.Group> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.Group>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.Group?

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Group_Arguments, viaduct.api.grts.Group>))
    }
    @ResolverFor(typeName = "Query", fieldName = "myGroups", isSelective = true, isBatching = false)
    abstract class MyGroups : viaduct.api.ResolverBase<viaduct.api.grts.GroupCollection>, viaduct.api.ConnectionResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_MyGroups_Arguments, viaduct.api.grts.GroupCollection>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_MyGroups_Arguments, viaduct.api.grts.GroupCollection>
        ) : viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_MyGroups_Arguments, viaduct.api.grts.GroupCollection> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.GroupCollection>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.GroupCollection>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupCollection> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.GroupCollection>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupCollection> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.GroupCollection>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.GroupCollection

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_MyGroups_Arguments, viaduct.api.grts.GroupCollection>))
    }
    @ResolverFor(typeName = "Query", fieldName = "requestableAssets", isSelective = false, isBatching = false)
    abstract class RequestableAssets : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.RequestableAsset>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_RequestableAssets_Arguments, kotlin.collections.List<viaduct.api.grts.RequestableAsset>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_RequestableAssets_Arguments, viaduct.api.grts.RequestableAsset>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_RequestableAssets_Arguments, viaduct.api.grts.RequestableAsset> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.RequestableAsset>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_RequestableAssets_Arguments, viaduct.api.grts.RequestableAsset>))
    }
    @ResolverFor(typeName = "Query", fieldName = "pendingAccessRequests", isSelective = true, isBatching = false)
    abstract class PendingAccessRequests : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.AccessRequest>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PendingAccessRequests_Arguments, kotlin.collections.List<viaduct.api.grts.AccessRequest>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PendingAccessRequests_Arguments, viaduct.api.grts.AccessRequest>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PendingAccessRequests_Arguments, viaduct.api.grts.AccessRequest> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.AccessRequest>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.AccessRequest>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.AccessRequest> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.AccessRequest>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.AccessRequest> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.AccessRequest>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.AccessRequest>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PendingAccessRequests_Arguments, viaduct.api.grts.AccessRequest>))
    }
    @ResolverFor(typeName = "Query", fieldName = "dashboardSummary", isSelective = false, isBatching = false)
    abstract class DashboardSummary : viaduct.api.ResolverBase<viaduct.api.grts.DashboardSummary>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.DashboardSummary>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.DashboardSummary>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.DashboardSummary> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.DashboardSummary

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.DashboardSummary>))
    }
    @ResolverFor(typeName = "Query", fieldName = "myPerson", isSelective = true, isBatching = false)
    abstract class MyPerson : viaduct.api.ResolverBase<viaduct.api.grts.Person?>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.Person?>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.Person>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.Person> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.Person>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.Person>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.Person> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.Person>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.Person> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.Person>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.Person?

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.Person>))
    }
    @ResolverFor(typeName = "Query", fieldName = "tenantAssets", isSelective = true, isBatching = false)
    abstract class TenantAssets : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.TenantAsset>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, kotlin.collections.List<viaduct.api.grts.TenantAsset>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.TenantAsset>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.TenantAsset> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.TenantAsset>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.TenantAsset>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.TenantAsset> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.TenantAsset>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.TenantAsset> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.TenantAsset>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.TenantAsset>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.TenantAsset>))
    }
    @ResolverFor(typeName = "Query", fieldName = "tenantAsset", isSelective = true, isBatching = false)
    abstract class TenantAsset : viaduct.api.ResolverBase<viaduct.api.grts.TenantAsset?>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_TenantAsset_Arguments, viaduct.api.grts.TenantAsset?>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_TenantAsset_Arguments, viaduct.api.grts.TenantAsset>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_TenantAsset_Arguments, viaduct.api.grts.TenantAsset> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.TenantAsset>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.TenantAsset>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.TenantAsset> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.TenantAsset>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.TenantAsset> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.TenantAsset>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.TenantAsset?

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_TenantAsset_Arguments, viaduct.api.grts.TenantAsset>))
    }
    @ResolverFor(typeName = "Query", fieldName = "syncJob", isSelective = true, isBatching = false)
    abstract class SyncJob : viaduct.api.ResolverBase<viaduct.api.grts.SyncJob?>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_SyncJob_Arguments, viaduct.api.grts.SyncJob?>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_SyncJob_Arguments, viaduct.api.grts.SyncJob>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_SyncJob_Arguments, viaduct.api.grts.SyncJob> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.SyncJob>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.SyncJob>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.SyncJob> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.SyncJob>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.SyncJob> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.SyncJob>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.SyncJob?

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_SyncJob_Arguments, viaduct.api.grts.SyncJob>))
    }
    @ResolverFor(typeName = "Query", fieldName = "myExternalIdentities", isSelective = true, isBatching = false)
    abstract class MyExternalIdentities : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.ExternalIdentity>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, kotlin.collections.List<viaduct.api.grts.ExternalIdentity>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.ExternalIdentity>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.ExternalIdentity> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalIdentity>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalIdentity>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentity> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalIdentity>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentity> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalIdentity>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.ExternalIdentity>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.ExternalIdentity>))
    }
    @ResolverFor(typeName = "Query", fieldName = "persons", isSelective = true, isBatching = false)
    abstract class Persons : viaduct.api.ResolverBase<viaduct.api.grts.PersonCollection>, viaduct.api.ConnectionResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Persons_Arguments, viaduct.api.grts.PersonCollection>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Persons_Arguments, viaduct.api.grts.PersonCollection>
        ) : viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Persons_Arguments, viaduct.api.grts.PersonCollection> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.PersonCollection>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.PersonCollection>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.PersonCollection> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.PersonCollection>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.PersonCollection> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.PersonCollection>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.PersonCollection

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_Persons_Arguments, viaduct.api.grts.PersonCollection>))
    }
    @ResolverFor(typeName = "Query", fieldName = "externalIdentities", isSelective = true, isBatching = false)
    abstract class ExternalIdentities : viaduct.api.ResolverBase<viaduct.api.grts.ExternalIdentityCollection>, viaduct.api.ConnectionResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentityCollection>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentityCollection>
        ) : viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentityCollection> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalIdentityCollection>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalIdentityCollection>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentityCollection> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalIdentityCollection>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentityCollection> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalIdentityCollection>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ExternalIdentityCollection

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentityCollection>))
    }
    @ResolverFor(typeName = "Query", fieldName = "personExternalIdentities", isSelective = true, isBatching = false)
    abstract class PersonExternalIdentities : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.ExternalIdentity>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PersonExternalIdentities_Arguments, kotlin.collections.List<viaduct.api.grts.ExternalIdentity>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PersonExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentity>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PersonExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentity> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalIdentity>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalIdentity>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentity> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalIdentity>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalIdentity> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalIdentity>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.ExternalIdentity>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_PersonExternalIdentities_Arguments, viaduct.api.grts.ExternalIdentity>))
    }
    @ResolverFor(typeName = "Query", fieldName = "externalGroupsByTenant", isSelective = false, isBatching = false)
    abstract class ExternalGroupsByTenant : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.TenantAssetSummary>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalGroupsByTenant_Arguments, kotlin.collections.List<viaduct.api.grts.TenantAssetSummary>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalGroupsByTenant_Arguments, viaduct.api.grts.TenantAssetSummary>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalGroupsByTenant_Arguments, viaduct.api.grts.TenantAssetSummary> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.TenantAssetSummary>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_ExternalGroupsByTenant_Arguments, viaduct.api.grts.TenantAssetSummary>))
    }
    @ResolverFor(typeName = "Query", fieldName = "hasTenantPermission", isSelective = false, isBatching = false)
    abstract class HasTenantPermission : viaduct.api.ResolverBase<kotlin.Boolean>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_HasTenantPermission_Arguments, kotlin.Boolean>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_HasTenantPermission_Arguments, viaduct.api.types.CompositeOutput.NotComposite>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_HasTenantPermission_Arguments, viaduct.api.types.CompositeOutput.NotComposite> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): kotlin.Boolean

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.grts.Query_HasTenantPermission_Arguments, viaduct.api.types.CompositeOutput.NotComposite>))
    }
    @ResolverFor(typeName = "Query", fieldName = "pendingOnboardingRequests", isSelective = true, isBatching = false)
    abstract class PendingOnboardingRequests : viaduct.api.ResolverBase<kotlin.collections.List<viaduct.api.grts.OnboardingRequest>>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, kotlin.collections.List<viaduct.api.grts.OnboardingRequest>>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.OnboardingRequest>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.OnboardingRequest>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.OnboardingRequest> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.OnboardingRequest>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.OnboardingRequest> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.OnboardingRequest>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): kotlin.collections.List<viaduct.api.grts.OnboardingRequest>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest>))
    }
    @ResolverFor(typeName = "Query", fieldName = "myOnboardingRequest", isSelective = true, isBatching = false)
    abstract class MyOnboardingRequest : viaduct.api.ResolverBase<viaduct.api.grts.OnboardingRequest?>, viaduct.api.FieldResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest?>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest>
        ) : viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.OnboardingRequest>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.OnboardingRequest>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.OnboardingRequest> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.OnboardingRequest>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.OnboardingRequest> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.OnboardingRequest>).ownedSelections()
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.OnboardingRequest?

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.FieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Query, viaduct.api.types.Arguments.NoArguments, viaduct.api.grts.OnboardingRequest>))
    }
}