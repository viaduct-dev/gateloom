package com.example.tenants.core

import com.example.persistence.RecordModel
import com.example.persistence.StorageModule
import com.example.services.*

/** Persistence records owned by this module; schema placement is defined in pg-persistence.yaml. */
class CoreStorageModule : StorageModule {
    override val models = listOf(
        RecordModel("Group", CheckboxGroupEntity.serializer().descriptor),
        RecordModel("GroupMember", GroupMemberEntity.serializer().descriptor),
        RecordModel("Person", PersonEntity.serializer().descriptor),
        RecordModel("ExternalGroup", ExternalGroupEntity.serializer().descriptor),
        RecordModel("ExternalGroupAccess", ExternalGroupAccessEntity.serializer().descriptor),
        RecordModel("ExternalIdentity", ExternalIdentityEntity.serializer().descriptor),
        RecordModel("TenantAsset", TenantAssetEntity.serializer().descriptor),
        RecordModel("TenantAssetPolicy", TenantAssetPolicyEntity.serializer().descriptor),
        RecordModel("SyncJob", SyncJobEntity.serializer().descriptor),
        RecordModel("AccessRequest", AccessRequestEntity.serializer().descriptor),
        RecordModel("ImportRequest", ImportRequestEntity.serializer().descriptor),
        RecordModel("OnboardingRequest", OnboardingRequestEntity.serializer().descriptor),
        RecordModel("AuditEvent", listOf("id")),
    )
    override val functions = setOf<String>("storageSetUserAdmin", "storageGetUserById", "storageGetAllUsers", "storageSearchUsers", "storageDeleteUser", "storageCheckTenantPermission", "storageClaimSyncJob", "storageLatestSyncJob", "storageCreateSyncJob", "storageUpsertPerson", "storageUpsertExternalIdentity", "storageMergePersons")
}
