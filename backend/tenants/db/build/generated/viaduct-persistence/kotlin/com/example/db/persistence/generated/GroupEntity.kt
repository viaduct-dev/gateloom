package com.example.db.persistence.generated

open class GroupEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var name: String = ""

    open var description: String? = null

    open var createdBy: java.util.UUID = java.util.UUID(0, 0)

    open var status: GroupStatusValue = GroupStatusValue.values().first()

    open var members: MutableList<GroupMemberEntity> = mutableListOf()

    open var externalAccesses: MutableList<ExternalGroupAccessEntity> = mutableListOf()

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN

    open var updatedAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN
}
