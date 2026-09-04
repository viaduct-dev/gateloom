package com.example.db.persistence.generated

open class PersonEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var displayName: String? = null

    open var email: String? = null

    open var authUserId: java.util.UUID? = null

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
