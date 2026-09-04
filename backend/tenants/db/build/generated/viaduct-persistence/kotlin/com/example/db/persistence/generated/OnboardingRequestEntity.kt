package com.example.db.persistence.generated

open class OnboardingRequestEntity {

    open var internalId: java.util.UUID = java.util.UUID(0, 0)

    open var id: String = ""

    open var person: PersonEntity = PersonEntity()

    open var status: OnboardingRequestStatusValue = OnboardingRequestStatusValue.values().first()

    open var githubUsername: String? = null

    open var githubUserId: String? = null

    open var discordUsername: String? = null

    open var discordUserId: String? = null

    open var googleEmail: String? = null

    open var notificationEmail: String? = null

    open var submittedAt: java.time.OffsetDateTime? = null

    open var reviewedBy: java.util.UUID? = null

    open var reviewedAt: java.time.OffsetDateTime? = null

    open var reviewerNote: String? = null

    open var createdAt: java.time.OffsetDateTime = java.time.OffsetDateTime.MIN

    open var requiresApproval: Boolean = false
}
