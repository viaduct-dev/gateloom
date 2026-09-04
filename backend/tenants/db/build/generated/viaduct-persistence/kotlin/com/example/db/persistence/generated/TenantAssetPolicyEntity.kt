package com.example.db.persistence.generated

open class TenantAssetPolicyEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var tenantAsset: TenantAssetEntity = TenantAssetEntity()

    open var group: GroupEntity = GroupEntity()

    open var permission: TenantPermissionValue = TenantPermissionValue.values().first()

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
