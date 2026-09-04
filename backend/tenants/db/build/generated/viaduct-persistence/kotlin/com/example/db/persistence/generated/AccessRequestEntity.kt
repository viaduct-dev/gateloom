package com.example.db.persistence.generated

open class AccessRequestEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var tenantName: String = ""

    open var externalGroup: ExternalGroupEntity = ExternalGroupEntity()

    open var group: GroupEntity = GroupEntity()

    open var requestedPermission: String = ""

    open var status: AccessRequestStatusValue = AccessRequestStatusValue.values().first()

    open var requestedBy: java.util.UUID = java.util.UUID(0, 0)

    open var reviewedBy: java.util.UUID? = null

    open var requestedAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN

    open var reviewedAt: java.time.OffsetDateTime? = null

    open var reviewerNote: String? = null
}
