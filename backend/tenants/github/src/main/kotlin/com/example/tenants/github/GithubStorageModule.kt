package com.example.tenants.github

import com.example.persistence.RecordModel
import com.example.persistence.StorageModule
import com.example.services.*

/** Persistence records owned by this module; schema placement is defined in pg-persistence.yaml. */
class GithubStorageModule : StorageModule {
    override val models = listOf(
        RecordModel("GitHubTeamGroup", GitHubTeamGroupEntity.serializer().descriptor),
        RecordModel("GitHubOrgGroup", GitHubOrgGroupEntity.serializer().descriptor),
        RecordModel("GitHubTeamMembership", GitHubTeamMembershipEntity.serializer().descriptor),
        RecordModel("GitHubOrgMembership", GitHubOrgMembershipEntity.serializer().descriptor),
    )
    override val functions = setOf<String>()
}
