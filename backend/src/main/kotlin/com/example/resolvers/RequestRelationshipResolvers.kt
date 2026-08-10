package com.example.resolvers

import com.example.resolvers.resolverbases.ImportRequestResolvers
import com.example.resolvers.resolverbases.OnboardingRequestResolvers
import com.example.subtree.groupRootRef
import viaduct.api.grts.Group
import viaduct.api.grts.Person
import viaduct.api.resolver.Resolver

@Resolver(objectValueFragment = "fragment _ on ImportRequest { id }")
class ImportRequestResultGroupResolver : ImportRequestResolvers.ResultGroup() {
    override suspend fun resolve(ctx: Context): Group? {
        val requestId = ctx.getObjectValue().getId().internalID
        val groupId = ctx.authenticatedClient.getImportRequestById(requestId)
            ?.result_group_id
            ?: return null
        return ctx.groupRootRef(groupId)
    }
}

@Resolver(objectValueFragment = "fragment _ on OnboardingRequest { id }")
class OnboardingRequestPersonResolver : OnboardingRequestResolvers.Person() {
    override suspend fun resolve(ctx: Context): Person {
        val requestId = ctx.getObjectValue().getId().internalID
        val personId = ctx.authenticatedClient.getOnboardingRequestById(requestId)
            ?.person_id
            ?: error("Onboarding request not found: $requestId")
        return ctx.authenticatedClient.getPersonById(personId)
            ?.toGrt(ctx)
            ?: error("Person not found: $personId")
    }
}
