package com.example.resolvers

import com.example.services.ExternalIdentityEntity
import com.example.services.PersonEntity
import com.example.services.SyncJobEntity
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.Person
import viaduct.api.grts.SyncJob
import viaduct.api.grts.SyncJobAction
import viaduct.api.grts.SyncJobStatus

// Shared entity->GRT mappers for Person/SyncJob/ExternalIdentity, used by mutation resolvers
// that still build these GRTs by hand (myPerson/persons/syncJob/myExternalIdentities/
// personExternalIdentities now go through SubtreeClient instead — see ViaAccessSubtree.kt).

internal fun PersonEntity.toGrt(ctx: ExecutionContext): Person =
    Person.Builder(ctx)
        .id(ctx.globalIDFor(Person.Reflection, id))
        .displayName(display_name)
        .email(email)
        .authUserId(auth_user_id)
        .createdAt(created_at.toGraphQLInstant())
        .build()

internal fun SyncJobEntity.toGrt(ctx: ExecutionContext): SyncJob =
    SyncJob.Builder(ctx)
        .id(ctx.globalIDFor(SyncJob.Reflection, id))
        .groupType(group_type)
        .tenantName(tenant_name)
        .action(SyncJobAction.valueOf(action))
        .status(SyncJobStatus.valueOf(status))
        .planSummary(plan_summary)
        .lastError(last_error)
        .attemptCount(attempt_count)
        .nextRetryAt(next_retry_at.toGraphQLInstantOrNull())
        .createdAt(created_at.toGraphQLInstant())
        .completedAt(completed_at.toGraphQLInstantOrNull())
        .build()

internal fun ExternalIdentityEntity.toGrt(ctx: ExecutionContext): ExternalIdentity =
    ExternalIdentity.Builder(ctx)
        .id(ctx.globalIDFor(ExternalIdentity.Reflection, id))
        .provider(provider)
        .externalUserId(external_user_id)
        .externalUsername(external_username)
        .verifiedAt(verified_at.toGraphQLInstantOrNull())
        .createdAt(created_at.toGraphQLInstant())
        .build()
