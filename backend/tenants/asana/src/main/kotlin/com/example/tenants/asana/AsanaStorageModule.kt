package com.example.tenants.asana

import com.example.persistence.RecordModel
import com.example.persistence.StorageModule
import com.example.services.*

/** Persistence records owned by this module; schema placement is defined in pg-persistence.yaml. */
class AsanaStorageModule : StorageModule {
    override val models = listOf(
        RecordModel("AsanaProjectGroup", AsanaProjectGroupEntity.serializer().descriptor),
        RecordModel("AsanaProjectMembership", AsanaProjectMembershipEntity.serializer().descriptor),
    )
    override val functions = setOf<String>()
}
