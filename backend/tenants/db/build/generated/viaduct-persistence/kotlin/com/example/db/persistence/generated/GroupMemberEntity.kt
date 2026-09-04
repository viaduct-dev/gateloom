package com.example.db.persistence.generated

open class GroupMemberEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var person: PersonEntity = PersonEntity()

    open var joinedAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
