package com.example.checkers

import com.example.AuthenticatedSupabaseClient
import com.example.GraphQLRequestContext
import com.example.config.RequestContext
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import viaduct.engine.api.CheckerResult
import viaduct.engine.api.EngineExecutionContext
import viaduct.engine.api.EngineObjectData
import viaduct.engine.api.spi.CheckerExecutor
import viaduct.service.api.spi.DecodedGlobalID
import viaduct.service.api.spi.GlobalIDCodec

/**
 * Direct unit test of GroupMembershipCheckerExecutor's deny branch. No current resolver
 * reaches the checker for a non-member — every caller of Query.group/groupRootRef pre-checks
 * membership via an RLS-scoped read, and admins bypass the checker entirely — so this exercises
 * the checker in isolation rather than through a real end-to-end GraphQL request. Uses a real
 * AuthenticatedSupabaseClient backed by a MockEngine standing in for the is_group_member RPC
 * call, rather than mocking the class directly, since MockK can't intercept its suspend methods.
 */
class GroupMembershipCheckerExecutorTest : FunSpec({
    val groupUuid = "11111111-1111-1111-1111-111111111111"
    val encodedGroupId = "Group:$groupUuid"

    fun authenticatedClientReturning(isGroupMember: Boolean): AuthenticatedSupabaseClient {
        val engine = MockEngine {
            respond(
                content = isGroupMember.toString(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        return AuthenticatedSupabaseClient(
            httpClient = HttpClient(engine),
            accessToken = "test-token",
            supabaseUrl = "http://127.0.0.1:54321",
            supabaseKey = "test-anon-key",
        )
    }

    fun fakeContext(isAdmin: Boolean, isGroupMember: Boolean): EngineExecutionContext {
        val requestContext = RequestContext(
            graphQLContext = GraphQLRequestContext(
                userId = "outsider-user-id",
                accessToken = "test-token",
                isAdmin = isAdmin,
            ),
            authenticatedClient = authenticatedClientReturning(isGroupMember),
        )

        val globalIDCodec = mockk<GlobalIDCodec>()
        every { globalIDCodec.deserialize(encodedGroupId) } returns DecodedGlobalID("Group", groupUuid)

        val engineContext = mockk<EngineExecutionContext>()
        every { engineContext.requestContext } returns requestContext
        every { engineContext.globalIDCodec } returns globalIDCodec

        return engineContext
    }

    suspend fun runChecker(isAdmin: Boolean, isGroupMember: Boolean): CheckerResult {
        val executor = GroupMembershipCheckerExecutor(groupTypeName = "Group")
        val objectData = mockk<EngineObjectData.Sync>()
        coEvery { objectData.fetchOrNull("id") } returns encodedGroupId
        return executor.execute(
            arguments = emptyMap(),
            objectDataMap = mapOf("groupId" to objectData),
            context = fakeContext(isAdmin = isAdmin, isGroupMember = isGroupMember),
            checkerType = CheckerExecutor.CheckerType.TYPE,
        )
    }

    test("denies a non-admin who is not a member of the group") {
        val result = runChecker(isAdmin = false, isGroupMember = false)
        result.shouldBeInstanceOf<CheckerResult.Error>()
    }

    test("allows a non-admin who is a member of the group") {
        val result = runChecker(isAdmin = false, isGroupMember = true)
        result.shouldBeInstanceOf<CheckerResult.Success>()
    }

    test("allows an admin regardless of membership") {
        val result = runChecker(isAdmin = true, isGroupMember = false)
        result.shouldBeInstanceOf<CheckerResult.Success>()
    }
})
