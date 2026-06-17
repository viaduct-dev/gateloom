package com.example.resolvers

import com.example.resolvers.resolverbases.GroupResolvers
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group
import viaduct.api.grts.GroupMember
import viaduct.api.grts.Person

@Resolver(objectValueFragment = "fragment _ on Group { id }")
class GroupMembersResolver : GroupResolvers.Members() {
    override suspend fun resolve(ctx: Context): List<GroupMember> {
        val groupId = ctx.getObjectValue().getId().internalID
        val members = ctx.authenticatedClient.getGroupMembers(groupId)
        if (members.isEmpty()) return emptyList()

        val personIds = members.map { it.person_id }.distinct()
        val personsById = ctx.authenticatedClient.getPersonsByIds(personIds).associateBy { it.id }

        return members.map { m ->
            val personEntity = personsById[m.person_id]
            val personGrt = personEntity?.toGrt(ctx) ?: Person.Builder(ctx)
                .id(ctx.globalIDFor(Person.Reflection, m.person_id))
                .createdAt("")
                .build()
            GroupMember.Builder(ctx)
                .id(m.id)
                .person(personGrt)
                .joinedAt(m.joined_at)
                .build()
        }
    }
}
