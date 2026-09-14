package com.example.libs.resolversupport

import java.time.Instant

fun String.toGraphQLInstant(): Instant = Instant.parse(this)

fun String?.toGraphQLInstantOrNull(): Instant? = this?.toGraphQLInstant()
