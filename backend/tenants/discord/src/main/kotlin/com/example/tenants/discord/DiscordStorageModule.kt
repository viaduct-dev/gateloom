package com.example.tenants.discord

import com.example.persistence.RecordModel
import com.example.persistence.StorageModule
import com.example.services.*

/** Persistence records owned by this module; schema placement is defined in pg-persistence.yaml. */
class DiscordStorageModule : StorageModule {
    override val models = listOf(
        RecordModel("DiscordOrgGroup", DiscordOrgGroupEntity.serializer().descriptor),
        RecordModel("DiscordOrgMembership", DiscordOrgMembershipEntity.serializer().descriptor),
        RecordModel("DiscordServerRoleGroup", DiscordServerRoleGroupEntity.serializer().descriptor),
        RecordModel("DiscordServerRoleMembership", DiscordServerRoleMembershipEntity.serializer().descriptor),
    )
    override val functions = setOf<String>()
}
