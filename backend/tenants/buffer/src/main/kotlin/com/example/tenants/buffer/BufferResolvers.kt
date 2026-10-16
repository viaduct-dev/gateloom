package com.example.tenants.buffer

import com.example.resolvers.*

import com.example.tenants.buffer.resolverbases.QueryResolvers
import com.example.sync.BufferClient
import viaduct.api.grts.BufferPost
import viaduct.api.grts.BufferProfile
import viaduct.api.resolver.Resolver

@Resolver
class BufferProfilesQueryResolver(
    private val bufferClient: BufferClient?,
) : QueryResolvers.BufferProfiles() {
    override suspend fun resolve(ctx: Context): List<BufferProfile> {
        val client = bufferClient ?: return emptyList()
        return client.listProfiles().map { profile ->
            BufferProfile.Builder(ctx)
                .id(profile.id)
                .service(profile.service)
                .formattedUsername(profile.formattedUsername)
                .build()
        }
    }
}

@Resolver
class BufferPendingPostsQueryResolver(
    private val bufferClient: BufferClient?,
) : QueryResolvers.BufferPendingPosts() {
    override suspend fun resolve(ctx: Context): List<BufferPost> {
        val client = bufferClient ?: return emptyList()
        val profileId = ctx.arguments.profileId
        return client.listPendingUpdates(profileId).map { it.toGrt(ctx) }
    }
}

@Resolver
class BufferSentPostsQueryResolver(
    private val bufferClient: BufferClient?,
) : QueryResolvers.BufferSentPosts() {
    override suspend fun resolve(ctx: Context): List<BufferPost> {
        val client = bufferClient ?: return emptyList()
        val profileId = ctx.arguments.profileId
        return client.listSentUpdates(profileId).map { it.toGrt(ctx) }
    }
}

private fun BufferClient.Update.toGrt(ctx: viaduct.api.context.ExecutionContext): BufferPost =
    BufferPost.Builder(ctx)
        .id(id)
        .text(text)
        .status(status)
        .scheduledAt(scheduledAt?.let { java.time.Instant.ofEpochSecond(it).toString() })
        .createdAt(java.time.Instant.ofEpochSecond(createdAt).toString())
        .profileId(profileId)
        .build()
