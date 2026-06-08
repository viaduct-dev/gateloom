package com.example.resolvers

import com.example.resolvers.resolverbases.QueryResolvers
import com.example.services.GroupService
import com.example.services.PersonEntity
import com.example.services.PolicySummaryRow
import viaduct.api.resolver.Resolver
import viaduct.api.grts.Group
import viaduct.api.grts.GroupMember
import viaduct.api.grts.Person
import viaduct.api.grts.PolicySummaryEntry
import viaduct.api.grts.PolicySyncStatus

@Resolver
class GroupsQueryResolver(
    private val groupService: GroupService
) : QueryResolvers.Groups() {
    override suspend fun resolve(ctx: Context): List<Group> {
        val groupEntities = groupService.getUserGroups(ctx.authenticatedClient)
        if (groupEntities.isEmpty()) return emptyList()

        val groupIds = groupEntities.map { it.id }

        // Bulk fetch members, persons, and access summaries — fixed number of queries
        val membersByGroup = ctx.authenticatedClient.getGroupMembersForGroups(groupIds)
            .groupBy { it.group_id }
        val summariesByGroup = ctx.authenticatedClient.getPolicySummaryForGroups(groupIds)

        // Collect all unique person IDs across all groups and fetch them in one query
        val allPersonIds = membersByGroup.values.flatten().map { it.person_id }.distinct()
        val personsById = if (allPersonIds.isNotEmpty())
            ctx.authenticatedClient.getPersonsByIds(allPersonIds).associateBy { it.id }
        else emptyMap()

        return groupEntities.map { entity ->
            val members = (membersByGroup[entity.id] ?: emptyList()).map { m ->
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
            val summary = (summariesByGroup[entity.id] ?: emptyList()).map { it.toGrt(ctx) }

            Group.Builder(ctx)
                .id(ctx.globalIDFor(Group.Reflection, entity.id))
                .name(entity.name)
                .description(entity.description)
                .createdBy(entity.created_by)
                .status(viaduct.api.grts.GroupStatus.valueOf(entity.status))
                .members(members)
                .accessSummary(summary)
                .createdAt(entity.created_at)
                .updatedAt(entity.updated_at)
                .build()
        }
    }
}

internal fun PolicySummaryRow.toGrt(ctx: viaduct.api.context.ExecutionContext): PolicySummaryEntry =
    PolicySummaryEntry.Builder(ctx)
        .id(id)
        .externalGroupId(external_group_id)
        .groupType(group_type)
        .groupName(group_name)
        .externalId(external_id)
        .permission(permission)
        .syncStatus(PolicySyncStatus.valueOf(sync_status))
        .lastError(last_error)
        .build()
