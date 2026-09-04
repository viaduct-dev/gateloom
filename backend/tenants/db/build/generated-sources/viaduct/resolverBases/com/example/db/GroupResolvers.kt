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
object GroupResolvers {
    @ResolverFor(typeName = "Group", fieldName = "members", isSelective = true, isBatching = true)
    abstract class Members : viaduct.api.ResolverBase<viaduct.api.grts.GroupMemberCollection>, viaduct.api.ConnectionResolverBase<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_Members_Arguments, viaduct.api.grts.GroupMemberCollection>, viaduct.api.internal.BaseBatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_Members_Arguments, viaduct.api.grts.GroupMemberCollection>
        ) : viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_Members_Arguments, viaduct.api.grts.GroupMemberCollection> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.GroupMemberCollection>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.GroupMemberCollection>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupMemberCollection> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.GroupMemberCollection>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.GroupMemberCollection> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.GroupMemberCollection>).ownedSelections()
        }
        abstract suspend fun batchResolve(contexts: List<Context>): List<FieldValue<viaduct.api.grts.GroupMemberCollection>>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldBatchResolver(
            contexts: List<viaduct.api.context.BaseFieldExecutionContext<*, *, *>>
        ): Any? = batchResolve(contexts.map { Context(it as viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_Members_Arguments, viaduct.api.grts.GroupMemberCollection>) })
    }
    @ResolverFor(typeName = "Group", fieldName = "externalAccesses", isSelective = true, isBatching = true)
    abstract class ExternalAccesses : viaduct.api.ResolverBase<viaduct.api.grts.ExternalGroupAccessCollection>, viaduct.api.ConnectionResolverBase<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_ExternalAccesses_Arguments, viaduct.api.grts.ExternalGroupAccessCollection>, viaduct.api.internal.BaseBatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_ExternalAccesses_Arguments, viaduct.api.grts.ExternalGroupAccessCollection>
        ) : viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_ExternalAccesses_Arguments, viaduct.api.grts.ExternalGroupAccessCollection> by inner, viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalGroupAccessCollection>, viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalGroupAccessCollection>, InternalContext by (inner as InternalContext) {
            @Suppress("UNCHECKED_CAST")
            override fun selections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalGroupAccessCollection> =
                (inner as viaduct.api.context.SelectiveFieldExecutionContext<viaduct.api.grts.ExternalGroupAccessCollection>).selections()

            @Suppress("UNCHECKED_CAST")
            override fun ownedSelections(): viaduct.api.select.SelectionSet<viaduct.api.grts.ExternalGroupAccessCollection> =
                (inner as viaduct.api.context.ResolverOwnedSelectionsContext<viaduct.api.grts.ExternalGroupAccessCollection>).ownedSelections()
        }
        abstract suspend fun batchResolve(contexts: List<Context>): List<FieldValue<viaduct.api.grts.ExternalGroupAccessCollection>>

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldBatchResolver(
            contexts: List<viaduct.api.context.BaseFieldExecutionContext<*, *, *>>
        ): Any? = batchResolve(contexts.map { Context(it as viaduct.api.context.ConnectionFieldExecutionContext<viaduct.api.grts.Group, viaduct.api.grts.Query, viaduct.api.grts.Group_ExternalAccesses_Arguments, viaduct.api.grts.ExternalGroupAccessCollection>) })
    }
}