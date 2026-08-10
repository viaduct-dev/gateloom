package com.example.resolvers

import com.example.services.OnboardingRequestEntity
import viaduct.api.grts.OnboardingRequest
import viaduct.api.grts.OnboardingRequestStatus

internal fun OnboardingRequestEntity.toGrt(ctx: viaduct.api.context.ExecutionContext): OnboardingRequest =
    OnboardingRequest.Builder(ctx)
        .id(ctx.globalIDFor(OnboardingRequest.Reflection, id))
        .status(OnboardingRequestStatus.valueOf(status))
        .githubUsername(github_username)
        .githubUserId(github_user_id)
        .discordUsername(discord_username)
        .discordUserId(discord_user_id)
        .googleEmail(google_email)
        .notificationEmail(notification_email)
        .submittedAt(submitted_at.toGraphQLInstantOrNull())
        .reviewedBy(reviewed_by)
        .reviewedAt(reviewed_at.toGraphQLInstantOrNull())
        .reviewerNote(reviewer_note)
        .createdAt(created_at.toGraphQLInstant())
        .requiresApproval(requires_approval)
        .build()
