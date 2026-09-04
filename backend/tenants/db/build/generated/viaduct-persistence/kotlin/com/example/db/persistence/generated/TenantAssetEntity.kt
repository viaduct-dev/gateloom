package com.example.db.persistence.generated

open class TenantAssetEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var tenantName: String = ""

    open var policies: MutableList<TenantAssetPolicyEntity> = mutableListOf()

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
