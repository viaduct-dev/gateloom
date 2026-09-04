package com.example.db.persistence.generated

open class SyncJobEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var externalGroup: ExternalGroupEntity = ExternalGroupEntity()

    open var groupType: String = ""

    open var tenantName: String = ""

    open var action: SyncJobActionValue = SyncJobActionValue.values().first()

    open var status: SyncJobStatusValue = SyncJobStatusValue.values().first()

    open var planSummary: String? = null

    open var lastError: String? = null

    open var attemptCount: Int = 0

    open var nextRetryAt: java.time.OffsetDateTime? = null

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN

    open var completedAt: java.time.OffsetDateTime? = null
}
