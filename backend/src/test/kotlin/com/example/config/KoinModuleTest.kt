package com.example.config

import com.example.tenants.github.AvailableGitHubOrgsQueryResolver
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.types.shouldBeInstanceOf
import org.koin.dsl.koinApplication

class KoinModuleTest : FunSpec({
    test("GitHub resolvers can be constructed when optional credentials are absent") {
        val koin = koinApplication {
            modules(appModule("http://localhost:54321", "test-key"))
        }.koin

        koin.get<AvailableGitHubOrgsQueryResolver>()
            .shouldBeInstanceOf<AvailableGitHubOrgsQueryResolver>()
    }
})
