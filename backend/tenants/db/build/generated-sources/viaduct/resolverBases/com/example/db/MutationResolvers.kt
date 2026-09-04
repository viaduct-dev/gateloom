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
object MutationResolvers {
    @ResolverFor(typeName = "Mutation", fieldName = "createGroup", isSelective = false, isBatching = false)
    abstract class CreateGroup : viaduct.api.ResolverBase<viaduct.api.grts.CreateGroupPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreateGroup_Arguments, viaduct.api.grts.CreateGroupPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreateGroup_Arguments, viaduct.api.grts.CreateGroupPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreateGroup_Arguments, viaduct.api.grts.CreateGroupPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.CreateGroupPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreateGroup_Arguments, viaduct.api.grts.CreateGroupPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "updateGroup", isSelective = false, isBatching = false)
    abstract class UpdateGroup : viaduct.api.ResolverBase<viaduct.api.grts.UpdateGroupPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdateGroup_Arguments, viaduct.api.grts.UpdateGroupPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdateGroup_Arguments, viaduct.api.grts.UpdateGroupPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdateGroup_Arguments, viaduct.api.grts.UpdateGroupPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.UpdateGroupPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdateGroup_Arguments, viaduct.api.grts.UpdateGroupPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "addGroupMember", isSelective = false, isBatching = false)
    abstract class AddGroupMember : viaduct.api.ResolverBase<viaduct.api.grts.AddGroupMemberPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_AddGroupMember_Arguments, viaduct.api.grts.AddGroupMemberPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_AddGroupMember_Arguments, viaduct.api.grts.AddGroupMemberPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_AddGroupMember_Arguments, viaduct.api.grts.AddGroupMemberPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.AddGroupMemberPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_AddGroupMember_Arguments, viaduct.api.grts.AddGroupMemberPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "removeGroupMember", isSelective = false, isBatching = false)
    abstract class RemoveGroupMember : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveGroupMember_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveGroupMember_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveGroupMember_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveGroupMember_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "deleteGroup", isSelective = false, isBatching = false)
    abstract class DeleteGroup : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeleteGroup_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeleteGroup_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeleteGroup_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeleteGroup_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "archiveGroup", isSelective = false, isBatching = false)
    abstract class ArchiveGroup : viaduct.api.ResolverBase<viaduct.api.grts.ArchiveGroupPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ArchiveGroup_Arguments, viaduct.api.grts.ArchiveGroupPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ArchiveGroup_Arguments, viaduct.api.grts.ArchiveGroupPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ArchiveGroup_Arguments, viaduct.api.grts.ArchiveGroupPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ArchiveGroupPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ArchiveGroup_Arguments, viaduct.api.grts.ArchiveGroupPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "clearGroup", isSelective = false, isBatching = false)
    abstract class ClearGroup : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ClearGroup_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ClearGroup_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ClearGroup_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ClearGroup_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "requestGroupAccess", isSelective = false, isBatching = false)
    abstract class RequestGroupAccess : viaduct.api.ResolverBase<viaduct.api.grts.AccessRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RequestGroupAccess_Arguments, viaduct.api.grts.AccessRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RequestGroupAccess_Arguments, viaduct.api.grts.AccessRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RequestGroupAccess_Arguments, viaduct.api.grts.AccessRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.AccessRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RequestGroupAccess_Arguments, viaduct.api.grts.AccessRequestPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "approveAccessRequest", isSelective = false, isBatching = false)
    abstract class ApproveAccessRequest : viaduct.api.ResolverBase<viaduct.api.grts.AccessRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.AccessRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "rejectAccessRequest", isSelective = false, isBatching = false)
    abstract class RejectAccessRequest : viaduct.api.ResolverBase<viaduct.api.grts.AccessRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.AccessRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "cancelAccessRequest", isSelective = false, isBatching = false)
    abstract class CancelAccessRequest : viaduct.api.ResolverBase<viaduct.api.grts.AccessRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CancelAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CancelAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CancelAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.AccessRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CancelAccessRequest_Arguments, viaduct.api.grts.AccessRequestPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "createPerson", isSelective = false, isBatching = false)
    abstract class CreatePerson : viaduct.api.ResolverBase<viaduct.api.grts.PersonPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreatePerson_Arguments, viaduct.api.grts.PersonPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreatePerson_Arguments, viaduct.api.grts.PersonPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreatePerson_Arguments, viaduct.api.grts.PersonPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.PersonPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_CreatePerson_Arguments, viaduct.api.grts.PersonPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "updatePerson", isSelective = false, isBatching = false)
    abstract class UpdatePerson : viaduct.api.ResolverBase<viaduct.api.grts.PersonPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdatePerson_Arguments, viaduct.api.grts.PersonPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdatePerson_Arguments, viaduct.api.grts.PersonPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdatePerson_Arguments, viaduct.api.grts.PersonPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.PersonPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_UpdatePerson_Arguments, viaduct.api.grts.PersonPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "deletePerson", isSelective = false, isBatching = false)
    abstract class DeletePerson : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeletePerson_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeletePerson_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeletePerson_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_DeletePerson_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "removeExternalIdentity", isSelective = false, isBatching = false)
    abstract class RemoveExternalIdentity : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveExternalIdentity_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveExternalIdentity_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveExternalIdentity_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RemoveExternalIdentity_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "setIdentity", isSelective = false, isBatching = false)
    abstract class SetIdentity : viaduct.api.ResolverBase<viaduct.api.grts.ExternalIdentityPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetIdentity_Arguments, viaduct.api.grts.ExternalIdentityPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetIdentity_Arguments, viaduct.api.grts.ExternalIdentityPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetIdentity_Arguments, viaduct.api.grts.ExternalIdentityPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.ExternalIdentityPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetIdentity_Arguments, viaduct.api.grts.ExternalIdentityPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "grantTenantAccess", isSelective = false, isBatching = false)
    abstract class GrantTenantAccess : viaduct.api.ResolverBase<viaduct.api.grts.GrantTenantAccessPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantTenantAccess_Arguments, viaduct.api.grts.GrantTenantAccessPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantTenantAccess_Arguments, viaduct.api.grts.GrantTenantAccessPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantTenantAccess_Arguments, viaduct.api.grts.GrantTenantAccessPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.GrantTenantAccessPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantTenantAccess_Arguments, viaduct.api.grts.GrantTenantAccessPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "revokeTenantAccess", isSelective = false, isBatching = false)
    abstract class RevokeTenantAccess : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RevokeTenantAccess_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RevokeTenantAccess_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RevokeTenantAccess_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RevokeTenantAccess_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "grantGroupAccess", isSelective = false, isBatching = false)
    abstract class GrantGroupAccess : viaduct.api.ResolverBase<viaduct.api.grts.GrantGroupAccessPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantGroupAccess_Arguments, viaduct.api.grts.GrantGroupAccessPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantGroupAccess_Arguments, viaduct.api.grts.GrantGroupAccessPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantGroupAccess_Arguments, viaduct.api.grts.GrantGroupAccessPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.GrantGroupAccessPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_GrantGroupAccess_Arguments, viaduct.api.grts.GrantGroupAccessPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "setAssetRequestable", isSelective = false, isBatching = false)
    abstract class SetAssetRequestable : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetAssetRequestable_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetAssetRequestable_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetAssetRequestable_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SetAssetRequestable_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "mergePersons", isSelective = false, isBatching = false)
    abstract class MergePersons : viaduct.api.ResolverBase<viaduct.api.grts.VoidPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_MergePersons_Arguments, viaduct.api.grts.VoidPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_MergePersons_Arguments, viaduct.api.grts.VoidPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_MergePersons_Arguments, viaduct.api.grts.VoidPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.VoidPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_MergePersons_Arguments, viaduct.api.grts.VoidPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "inviteUser", isSelective = false, isBatching = false)
    abstract class InviteUser : viaduct.api.ResolverBase<viaduct.api.grts.PersonPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_InviteUser_Arguments, viaduct.api.grts.PersonPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_InviteUser_Arguments, viaduct.api.grts.PersonPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_InviteUser_Arguments, viaduct.api.grts.PersonPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.PersonPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_InviteUser_Arguments, viaduct.api.grts.PersonPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "submitOnboardingIdentities", isSelective = false, isBatching = false)
    abstract class SubmitOnboardingIdentities : viaduct.api.ResolverBase<viaduct.api.grts.OnboardingRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SubmitOnboardingIdentities_Arguments, viaduct.api.grts.OnboardingRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SubmitOnboardingIdentities_Arguments, viaduct.api.grts.OnboardingRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SubmitOnboardingIdentities_Arguments, viaduct.api.grts.OnboardingRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.OnboardingRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_SubmitOnboardingIdentities_Arguments, viaduct.api.grts.OnboardingRequestPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "approveOnboardingRequest", isSelective = false, isBatching = false)
    abstract class ApproveOnboardingRequest : viaduct.api.ResolverBase<viaduct.api.grts.OnboardingRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.OnboardingRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_ApproveOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload>))
    }
    @ResolverFor(typeName = "Mutation", fieldName = "rejectOnboardingRequest", isSelective = false, isBatching = false)
    abstract class RejectOnboardingRequest : viaduct.api.ResolverBase<viaduct.api.grts.OnboardingRequestPayload>, viaduct.api.MutationResolverBase<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload>, viaduct.api.internal.BaseUnbatchedFieldResolver {
        class Context(
            private val inner: viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload>
        ) : viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload> by inner, InternalContext by (inner as InternalContext) {
        }
        abstract suspend fun resolve(ctx: Context): viaduct.api.grts.OnboardingRequestPayload

        @Suppress("UNCHECKED_CAST")
        final override suspend fun invokeFieldResolver(
            context: viaduct.api.context.BaseFieldExecutionContext<*, *, *>
        ): Any? = resolve(Context(context as viaduct.api.context.MutationFieldExecutionContext<viaduct.api.grts.Query, viaduct.api.grts.Mutation, viaduct.api.grts.Mutation_RejectOnboardingRequest_Arguments, viaduct.api.grts.OnboardingRequestPayload>))
    }
}