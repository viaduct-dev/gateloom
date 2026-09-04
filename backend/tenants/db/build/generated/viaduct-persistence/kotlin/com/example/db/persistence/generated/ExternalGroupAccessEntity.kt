package com.example.db.persistence.generated

open class ExternalGroupAccessEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var policyType: String = ""

    open var group: GroupEntity = GroupEntity()

    open var externalGroup: ExternalGroupEntity = ExternalGroupEntity()

    open var permission: String = ""

    open var syncStatus: PolicySyncStatusValue = PolicySyncStatusValue.values().first()

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
