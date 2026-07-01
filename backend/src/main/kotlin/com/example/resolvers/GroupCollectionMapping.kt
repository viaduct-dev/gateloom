package com.example.resolvers

import com.example.services.CheckboxGroupEntity
import com.example.services.PolicySummaryRow
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.Group
import viaduct.api.grts.GroupCollection
import viaduct.api.grts.GroupMember
import viaduct.api.grts.GroupMemberCollection
import viaduct.api.grts.PolicySummaryEntry
import viaduct.api.grts.PolicySummaryEntryCollection
import viaduct.api.grts.PolicySyncStatus
import viaduct.api.select.SelectionSet

internal data class GroupFetchPlan(
    val includeMembers: Boolean = true,
    val includeMemberPersons: Boolean = true,
    val includeAccessSummary: Boolean = true,
)

internal fun SelectionSet<GroupCollection>.groupFetchPlan(): GroupFetchPlan {
    val groups = selectionSetFor(GroupCollection.Fields.nodes)
    val members = groups.selectionSetFor(Group.Fields.members)
    return GroupFetchPlan(
        includeMembers = groups.contains(Group.Fields.members),
        includeMemberPersons = members.selectionSetFor(GroupMemberCollection.Fields.nodes).contains(GroupMember.Fields.person),
        includeAccessSummary = groups.contains(Group.Fields.accessSummary),
    )
}

internal suspend fun List<CheckboxGroupEntity>.toGroupCollection(
    ctx: ExecutionContext,
    plan: GroupFetchPlan = GroupFetchPlan(),
): GroupCollection = GroupCollection.Builder(ctx).nodes(toGroupNodes(ctx, plan)).build()

internal suspend fun List<CheckboxGroupEntity>.toGroupNodes(
    ctx: ExecutionContext,
    plan: GroupFetchPlan = GroupFetchPlan(),
): List<Group> {
    if (isEmpty()) return emptyList()

    val groupIds = map { it.id }
    val membersByGroup =
        if (plan.includeMembers) ctx.authenticatedClient.getGroupMembersForGroups(groupIds).groupBy { it.group_id } else emptyMap()
    val summariesByGroup =
        if (plan.includeAccessSummary) ctx.authenticatedClient.getPolicySummaryForGroups(groupIds) else emptyMap()
    val personIds =
        if (plan.includeMemberPersons) membersByGroup.values.flatten().map { it.person_id }.distinct() else emptyList()
    val personsById =
        if (personIds.isNotEmpty()) ctx.authenticatedClient.getPersonsByIds(personIds).associateBy { it.id } else emptyMap()

    return map { entity ->
        val members = (membersByGroup[entity.id] ?: emptyList()).map { member ->
            GroupMember.Builder(ctx)
                .id(member.id)
                .joinedAt(member.joined_at)
                .apply {
                    if (plan.includeMemberPersons) {
                        person(
                            personsById[member.person_id]?.toGrt(ctx)
                                ?: error("Missing person ${member.person_id} for group member ${member.id}")
                        )
                    }
                }
                .build()
        }
        val summary = (summariesByGroup[entity.id] ?: emptyList()).map { it.toGrt(ctx) }

        Group.Builder(ctx)
            .id(ctx.globalIDFor(Group.Reflection, entity.id))
            .name(entity.name)
            .description(entity.description)
            .createdBy(entity.created_by)
            .status(viaduct.api.grts.GroupStatus.valueOf(entity.status))
            .members(GroupMemberCollection.Builder(ctx).nodes(members).build())
            .accessSummary(PolicySummaryEntryCollection.Builder(ctx).nodes(summary).build())
            .createdAt(entity.created_at)
            .updatedAt(entity.updated_at)
            .build()
    }
}

internal fun emptyGroupMembers(ctx: ExecutionContext): GroupMemberCollection =
    GroupMemberCollection.Builder(ctx).nodes(emptyList()).build()

internal fun emptyPolicySummary(ctx: ExecutionContext): PolicySummaryEntryCollection =
    PolicySummaryEntryCollection.Builder(ctx).nodes(emptyList()).build()

internal fun PolicySummaryRow.toGrt(ctx: ExecutionContext): PolicySummaryEntry =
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
