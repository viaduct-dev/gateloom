package com.example.resolvers

import com.example.buildUserError
import com.example.resolvers.resolverbases.MutationResolvers
import com.example.services.GroupService
import com.example.services.TenantPermission
import com.example.services.ViaAccessAuthorizationService
import com.example.services.ViaAccessService
import com.example.sync.GitHubOrgClient
import viaduct.api.resolver.Resolver
import viaduct.api.grts.ImportGitHubTeamPayload
import viaduct.api.grts.TeamImportSummary

@Resolver
class ImportGitHubTeamResolver(
    private val githubOrgClient: GitHubOrgClient?,
    private val viaAccessService: ViaAccessService,
    private val groupService: GroupService,
    private val authService: ViaAccessAuthorizationService,
) : MutationResolvers.ImportGitHubTeam() {
    override suspend fun resolve(ctx: Context): ImportGitHubTeamPayload {
        var teamImportSummary: viaduct.api.grts.TeamImportSummary? = null
        val errors = mutableListOf<viaduct.api.grts.UserError>()
        try {
            ctx.requireTenantPermission(authService, "github", TenantPermission.EDITOR)

            val input = ctx.arguments.input
            val groupId = input.groupId.internalID
            val externalGroupId = input.externalGroupId.internalID

            // Ensure a GitHubTeamMembership exists so future reconciliation (AddGroupMember,
            // RemoveGroupMember, ArchiveGroup) can find this group↔team relationship via
            // getExternalGroupsAffectedByGroup, which queries membership rows.
            viaAccessService.upsertGitHubTeamMembership(ctx.authenticatedClient, externalGroupId, groupId, "MEMBER")

            val client = githubOrgClient
            if (client == null) {
                teamImportSummary = TeamImportSummary.Builder(ctx)
                    .groupId(groupId)
                    .imported(0)
                    .alreadyMember(0)
                    .build()
            } else {
                val teamMembers = client.listTeamMembers(input.teamSlug)

                val existingMemberPersonIds = groupService
                    .getGroupMembers(authenticatedClient = ctx.authenticatedClient, groupId = groupId)
                    .map { it.person_id }
                    .toSet()

                val existingIdentitiesByExternalId = viaAccessService
                    .getExternalIdentitiesByProvider(ctx.authenticatedClient, "github")
                    .associateBy { it.external_user_id }

                var imported = 0
                var alreadyMember = 0

                for (member in teamMembers) {
                    val existingIdentity = existingIdentitiesByExternalId[member.id.toString()]

                    val personId = if (existingIdentity != null) {
                        existingIdentity.person_id
                    } else {
                        val person = viaAccessService.getOrCreatePerson(
                            ctx.authenticatedClient,
                            displayName = member.login,
                            email = member.email,
                        )
                        viaAccessService.upsertExternalIdentity(
                            ctx.authenticatedClient,
                            personId = person.id,
                            provider = "github",
                            externalUserId = member.id.toString(),
                            externalUsername = member.login,
                            verified = true,
                        )
                        person.id
                    }

                    if (existingMemberPersonIds.contains(personId)) {
                        alreadyMember++
                    } else {
                        groupService.addGroupMember(ctx.authenticatedClient, groupId, personId)
                        imported++
                    }
                }

                teamImportSummary = TeamImportSummary.Builder(ctx)
                    .groupId(groupId)
                    .imported(imported)
                    .alreadyMember(alreadyMember)
                    .build()
            }
            return ImportGitHubTeamPayload.Builder(ctx).userErrors(errors).teamImportSummary(teamImportSummary).build()
        } catch (e: Exception) {
            errors.add(ctx.buildUserError(e))
            return ImportGitHubTeamPayload.Builder(ctx).userErrors(errors).build()
        }
    }
}
