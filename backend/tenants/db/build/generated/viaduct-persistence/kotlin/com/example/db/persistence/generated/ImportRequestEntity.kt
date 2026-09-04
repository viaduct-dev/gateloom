package com.example.db.persistence.generated

open class ImportRequestEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var tenantName: String = ""

    open var teamSlug: String = ""

    open var teamName: String = ""

    open var org: String = ""

    open var groupName: String = ""

    open var status: ImportRequestStatusValue = ImportRequestStatusValue.values().first()

    open var requestedBy: java.util.UUID = java.util.UUID(0, 0)

    open var reviewedBy: java.util.UUID? = null

    open var requestedAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN

    open var reviewedAt: java.time.OffsetDateTime? = null

    open var reviewerNote: String? = null

    open var resultGroup: GroupEntity? = null

    open var resultImported: Int? = null

    open var resultAlreadyMember: Int? = null
}
