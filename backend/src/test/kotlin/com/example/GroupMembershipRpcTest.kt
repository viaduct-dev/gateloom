package com.example

import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.runBlocking

/**
 * Verifies AuthenticatedSupabaseClient.isGroupMember — the RPC call GroupMembershipChecker
 * uses to defer to the same `is_group_member` Postgres function the RLS policies on
 * groups/group_members rely on, instead of re-deriving membership in application code.
 */
class GroupMembershipRpcTest : FunSpec({
    val supabaseUrl = System.getenv("SUPABASE_URL") ?: "http://127.0.0.1:54321"
    val supabaseAnonKey = System.getenv("SUPABASE_ANON_KEY")
        ?: "sb_publishable_ACJWlzQHlZjBrEguHvfOxg_3BJgxAaH"
    val supabaseServiceKey = System.getenv("SUPABASE_SERVICE_ROLE_KEY")
        ?: "sb_secret_N7UND0UgjKTVK-Uodkm0Hg_xSvEMPvz"

    val om = jacksonObjectMapper()
    val adminHttp = HttpClient(CIO)
    fun adminHeaders(builder: HttpRequestBuilder) {
        builder.header("Authorization", "Bearer $supabaseServiceKey")
        builder.header("apikey", supabaseServiceKey)
        builder.header("Prefer", "return=representation")
        builder.contentType(ContentType.Application.Json)
    }

    test("isGroupMember returns true for a member and false for a non-member") {
        val ts = System.currentTimeMillis()
        val memberEmail = "member-rpc-test-$ts@example.com"
        val outsiderEmail = "outsider-rpc-test-$ts@example.com"
        val testPassword = "TestPassword123!"

        val memberClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
        memberClient.auth.signUpWith(Email) { email = memberEmail; password = testPassword }
        memberClient.auth.signInWith(Email) { email = memberEmail; password = testPassword }
        val memberToken = memberClient.auth.currentAccessTokenOrNull()
        val memberUserId = memberClient.auth.currentUserOrNull()?.id
        memberToken shouldNotBe null
        memberUserId shouldNotBe null

        val outsiderClient = createSupabaseClient(supabaseUrl, supabaseAnonKey) { install(Auth) }
        outsiderClient.auth.signUpWith(Email) { email = outsiderEmail; password = testPassword }
        outsiderClient.auth.signInWith(Email) { email = outsiderEmail; password = testPassword }
        val outsiderToken = outsiderClient.auth.currentAccessTokenOrNull()
        outsiderToken shouldNotBe null

        val groupId: String
        runBlocking {
            val memberPersonBody = adminHttp.get("$supabaseUrl/rest/v1/persons?auth_user_id=eq.$memberUserId&select=id") {
                header("Authorization", "Bearer $supabaseServiceKey")
                header("apikey", supabaseServiceKey)
            }.bodyAsText()
            val memberPersonId = om.readTree(memberPersonBody)[0]["id"].asText()

            val groupResp = adminHttp.post("$supabaseUrl/rest/v1/groups") {
                adminHeaders(this)
                setBody("""{"name":"membership-rpc-test-group-$ts","created_by":"$memberUserId"}""")
            }
            groupId = om.readTree(groupResp.bodyAsText())[0]["_uuid_id"].asText()

            adminHttp.post("$supabaseUrl/rest/v1/group_members") {
                adminHeaders(this)
                setBody("""{"group_id":"$groupId","person_id":"$memberPersonId"}""")
            }
        }

        val httpClient = HttpClient(CIO)
        val supabaseService = SupabaseService(supabaseUrl, supabaseAnonKey, httpClient)
        val memberAuthClient = supabaseService.createAuthenticatedClient(memberToken!!, httpClient)
        val outsiderAuthClient = supabaseService.createAuthenticatedClient(outsiderToken!!, httpClient)

        memberAuthClient.isGroupMember(groupId) shouldBe true
        outsiderAuthClient.isGroupMember(groupId) shouldBe false
    }
})
