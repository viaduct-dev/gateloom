package com.example.resolvers

import com.example.AuthenticatedSupabaseClient
import com.example.services.ViaAccessService

/**
 * Plain (non-GRT) shape mirroring the ProviderUserView GraphQL type. The GRT-touching
 * construction step lives per-module (duplicated) in each tenant that calls this — see
 * MutationSupport.kt's buildUserError for why: this data-fetching part has nothing to do
 * with Viaduct, but the final `ProviderUserView.Builder(ctx)` step does.
 */
data class ProviderUserViewData(
    val provider: String,
    val externalUserId: String,
    val externalUsername: String,
    val linkedUserId: String,
    val linkedUserEmail: String?,
    val verified: Boolean,
)

suspend fun fetchProviderUserViewData(
    client: AuthenticatedSupabaseClient,
    viaAccessService: ViaAccessService,
    groupIds: List<String>,
    provider: String,
): List<ProviderUserViewData> {
    val identities = viaAccessService.getProviderUsersForGroups(client, groupIds, provider)
    val personIds = identities.map { it.person_id }.distinct()
    val personsById = client.getPersonsByIds(personIds).associateBy { it.id }

    return identities.map { identity ->
        val person = personsById[identity.person_id]
        ProviderUserViewData(
            provider = identity.provider,
            externalUserId = identity.external_user_id,
            externalUsername = identity.external_username,
            linkedUserId = identity.person_id,
            linkedUserEmail = person?.email,
            verified = identity.verified_at != null,
        )
    }
}
