package com.example.services

import com.example.captureException
import com.example.SupabaseService
import io.github.jan.supabase.auth.user.UserInfo
import io.ktor.client.HttpClient
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

class AuthServiceTest : FunSpec({
    test("request context uses identity and admin status returned by token verification") {
        val verifiedUser = mockk<UserInfo>()
        val forgedAdminToken =
            "eyJhbGciOiJub25lIn0." +
                "eyJzdWIiOiJhdHRhY2tlciIsImFwcF9tZXRhZGF0YSI6eyJpc19hZG1pbiI6dHJ1ZX19." +
                "forged"
        var verifiedToken: String? = null

        every { verifiedUser.id } returns "verified-user-id"
        every { verifiedUser.appMetadata } returns buildJsonObject {
            put("is_admin", JsonPrimitive(false))
        }
        val supabaseService = fakeSupabaseService {
            verifiedToken = it
            verifiedUser
        }

        val context = AuthService(supabaseService).createRequestContext(forgedAdminToken)

        context.userId shouldBe "verified-user-id"
        context.isAdmin shouldBe false
        context.accessToken shouldBe forgedAdminToken
        verifiedToken shouldBe forgedAdminToken
    }

    test("request context creation fails when Supabase rejects the token") {
        val rejection = IllegalArgumentException("invalid token")
        val supabaseService = fakeSupabaseService { throw rejection }

        val result = captureException {
            AuthService(supabaseService).createRequestContext("header.payload.bad-signature")
        }

        result.exceptionOrNull() shouldBe rejection
    }
})

private fun fakeSupabaseService(
    verifier: suspend (String) -> UserInfo,
): SupabaseService = object : SupabaseService(
    supabaseUrl = "http://127.0.0.1:54321",
    supabaseKey = "test-key",
    httpClient = mockk<HttpClient>(relaxed = true),
) {
    override suspend fun verifyToken(accessToken: String): UserInfo = verifier(accessToken)
}
