package com.example.resolvers

import com.example.resolvers.resolverbases.GroupMemberResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Person

@Resolver(objectValueFragment = "fragment _ on GroupMember { id }")
class GroupMemberPersonResolver : GroupMemberResolvers.Person() {
    override suspend fun resolve(ctx: Context): Person {
        val memberId = ctx.getObjectValue().getId()
        val member = ctx.authenticatedClient.getGroupMemberById(memberId)
            ?: error("GroupMember not found: $memberId")
        val personEntity = ctx.authenticatedClient.getPersonById(member.person_id)
            ?: error("Person not found for member: $memberId")
        return personEntity.toGrt(ctx)
    }
}
