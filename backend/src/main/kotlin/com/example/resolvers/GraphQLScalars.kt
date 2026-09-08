package com.example.resolvers

import java.time.Instant

internal fun String.toGraphQLInstant(): Instant = Instant.parse(this)

internal fun String?.toGraphQLInstantOrNull(): Instant? = this?.toGraphQLInstant()
