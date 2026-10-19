package com.example.tenants.google

import com.example.persistence.RecordModel
import com.example.persistence.StorageModule
import com.example.services.*

/** Persistence records owned by this module; schema placement is defined in pg-persistence.yaml. */
class GoogleStorageModule : StorageModule {
    override val models = listOf(
        RecordModel("GoogleOrgGroup", GoogleOrgGroupEntity.serializer().descriptor),
        RecordModel("GoogleOrgMembership", GoogleOrgMembershipEntity.serializer().descriptor),
    )
    override val functions = setOf<String>("storageRegisterGoogleGroup", "storageCreateGoogleMembership", "storageDeleteGoogleMembership")
}
