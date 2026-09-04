package com.example.db.persistence.generated

open class ExternalIdentityEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var person: PersonEntity = PersonEntity()

    open var provider: String = ""

    open var externalUserId: String = ""

    open var externalUsername: String = ""

    open var verifiedAt: java.time.OffsetDateTime? = null

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
