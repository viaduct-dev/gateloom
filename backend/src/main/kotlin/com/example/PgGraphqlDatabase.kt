package com.example

import dev.viaduct.persistence.runtime.db.PgGraphqlEntity
import dev.viaduct.persistence.runtime.db.PgGraphqlMutationClient
import dev.viaduct.persistence.runtime.db.UpstreamGraphqlException
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import viaduct.api.types.Input

/** GraphQL-backed compatibility boundary while Gateloom's domain services retain their API. */
internal class PgGraphqlDatabase(
    private val httpClient: HttpClient,
    supabaseUrl: String,
    private val accessToken: String,
    private val apiKey: String,
) {
    private val endpoint = "$supabaseUrl/graphql/v1"
    private val json = Json { ignoreUnknownKeys = true }
    private val mutationClient = PgGraphqlMutationClient(httpClient, endpoint)

    suspend fun get(resource: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
        request(resource, Method.READ, block)

    suspend fun post(resource: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
        request(resource, Method.INSERT, block)

    suspend fun insert(
        resource: String,
        input: Input,
        block: HttpRequestBuilder.() -> Unit = {},
    ): DatabaseResponse {
        val table = TABLES[resource] ?: error("No pg_graphql mapping for '$resource'")
        val credentials = credentials(HttpRequestBuilder().apply(block))
        val root = mutationClient.insert(
            PgGraphqlEntity(table.type),
            input,
            "records { ${table.fields} }",
            credentials.headers,
        )
        return DatabaseResponse(HttpStatusCode.Created, records(root))
    }

    suspend fun patch(resource: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
        request(resource, Method.UPDATE, block)

    suspend fun delete(resource: String, block: HttpRequestBuilder.() -> Unit = {}): DatabaseResponse =
        request(resource, Method.DELETE, block)

    private suspend fun request(
        resource: String,
        method: Method,
        block: HttpRequestBuilder.() -> Unit,
    ): DatabaseResponse {
        if (resource.startsWith("rpc/")) return rpc(resource.removePrefix("rpc/"), block)
        val table = TABLES[resource] ?: error("No pg_graphql mapping for '$resource'")
        val builder = HttpRequestBuilder().apply(block)
        val credentials = credentials(builder)
        val parameters = builder.url.parameters.entries().associate { it.key to it.value.last() }
        val filter = filter(table, parameters)
        val body = requestBody(builder.body)
        val response =
            when (method) {
                Method.READ -> read(table, filter, parameters, credentials)
                Method.INSERT -> insert(table, body, parameters, credentials, builder.headers["Prefer"])
                Method.UPDATE -> update(table, body, filter, credentials)
                Method.DELETE -> delete(table, filter, credentials)
            }
        val status = if (method == Method.INSERT) HttpStatusCode.Created else HttpStatusCode.OK
        return DatabaseResponse(status, response)
    }

    private suspend fun read(
        table: Table,
        filter: JsonObject,
        parameters: Map<String, String>,
        credentials: Credentials,
    ): String {
        val first = parameters["limit"]?.toIntOrNull() ?: 10_000
        val order = parameters["order"]?.let(::orderLiteral)
        val orderArgument = order?.let { ", orderBy: [$it]" }.orEmpty()
        val document =
            "query Read(\$filter: ${table.type}Filter, \$first: Int) { " +
                "${table.collection}(filter: \$filter, first: \$first$orderArgument) { " +
                "edges { node { ${selection(table, parameters["select"])} } } } }"
        val root = executeElement(
            document = document,
            variables = buildJsonObject { put("filter", filter); put("first", first) },
            responseKey = table.collection,
            credentials = credentials,
        )
        val nodes = root.jsonObject["edges"]?.jsonArray.orEmpty().map { it.jsonObject.getValue("node") }
        return json.encodeToString(JsonArray(nodes.map(::toDatabaseNames)))
    }

    private suspend fun insert(
        table: Table,
        body: JsonElement,
        parameters: Map<String, String>,
        credentials: Credentials,
        prefer: String?,
    ): String {
        val values = if (body is JsonArray) body else JsonArray(listOf(body))
        if (parameters.containsKey("on_conflict") && values.size == 1) {
            val objectValue = values.single().jsonObject
            val conflictColumns = parameters.getValue("on_conflict").split(',')
            if (conflictColumns.all(objectValue::containsKey)) {
                val existing = update(table, values.single(), buildJsonObject {
                    conflictColumns.forEach { column ->
                        put(graphqlName(column), buildJsonObject { put("eq", objectValue.getValue(column)) })
                    }
                }, credentials)
                if (json.parseToJsonElement(existing).jsonArray.isNotEmpty()) return existing
            }
        }
        val root = try {
            mutationClient.insert(
                PgGraphqlEntity(table.type),
                toGraphqlNames(values).jsonArray,
                "records { ${table.fields} }",
                credentials.headers,
            )
        } catch (error: UpstreamGraphqlException) {
            if (prefer?.contains("resolution=ignore-duplicates") == true &&
                error.errors.all { it.message.contains("duplicate key value") }
            ) {
                return "[]"
            }
            throw error
        }
        return records(root)
    }

    private suspend fun update(table: Table, body: JsonElement, filter: JsonObject, credentials: Credentials): String {
        return records(mutationClient.update(
            PgGraphqlEntity(table.type),
            toGraphqlNames(body).jsonObject,
            filter,
            1_000_000,
            "records { ${table.fields} }",
            credentials.headers,
        ))
    }

    private suspend fun delete(table: Table, filter: JsonObject, credentials: Credentials): String {
        return records(mutationClient.delete(
            PgGraphqlEntity(table.type),
            filter,
            1_000_000,
            "records { ${table.fields} }",
            credentials.headers,
        ))
    }

    private suspend fun rpc(name: String, block: HttpRequestBuilder.() -> Unit): DatabaseResponse {
        val builder = HttpRequestBuilder().apply(block)
        val credentials = credentials(builder)
        val values = toGraphqlNames(requestBody(builder.body)).jsonObject
        val definition = RPCS[name] ?: error("No pg_graphql function mapping for '$name'")
        val arguments = definition.arguments.joinToString(", ") { "${it.graphqlName}: \$${it.graphqlName}" }
        val variables = buildJsonObject {
            definition.arguments.forEach { argument ->
                put(argument.graphqlName, values[argument.graphqlName] ?: JsonNull)
            }
        }
        val variableDefinitions = definition.arguments.joinToString(", ") { "\$${it.graphqlName}: ${it.type}" }
        val document = "${definition.operation} Rpc($variableDefinitions) { ${definition.field}($arguments) }"
        val value = executeElement(document, variables, definition.field, credentials)
        return DatabaseResponse(HttpStatusCode.OK, json.encodeToString(value))
    }

    private suspend fun executeElement(document: String, variables: JsonObject, responseKey: String, credentials: Credentials): JsonElement {
        val response = httpClient.post(endpoint) {
            header("Authorization", "Bearer ${credentials.accessToken}")
            header("apikey", credentials.apiKey)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("query", document); put("variables", variables) }.toString())
        }
        val envelope = json.parseToJsonElement(response.bodyAsText()).jsonObject
        val errors = envelope["errors"] as? JsonArray
        check(errors.isNullOrEmpty()) { errors?.joinToString { it.jsonObject["message"].toString() }.orEmpty() }
        return envelope.getValue("data").jsonObject.getValue(responseKey)
    }

    private fun credentials(builder: HttpRequestBuilder): Credentials = Credentials(
        accessToken = builder.headers["Authorization"]?.removePrefix("Bearer ") ?: accessToken,
        apiKey = builder.headers["apikey"] ?: apiKey,
    )

    private fun filter(table: Table, parameters: Map<String, String>): JsonObject =
        buildJsonObject {
            parameters.filterKeys { it !in CONTROL_PARAMETERS }.forEach { (column, expression) ->
                val (operator, raw) = expression.split('.', limit = 2).let {
                    if (it.size == 2) it[0] to it[1] else "eq" to it[0]
                }
                val value = filterValue(operator, raw)
                put(graphqlName(column), buildJsonObject { put(operator, value) })
            }
            parameters["or"]?.let { expression ->
                put("or", buildJsonArray {
                    parseList(expression).forEach { condition ->
                        val parts = condition.split('.', limit = 3)
                        require(parts.size == 3) { "Unsupported database filter condition: $condition" }
                        add(buildJsonObject {
                            put(graphqlName(parts[0]), buildJsonObject {
                                put(parts[1], filterValue(parts[1], parts[2]))
                            })
                        })
                    }
                })
            }
        }

    private fun filterValue(operator: String, raw: String): JsonElement = when (operator) {
        "in" -> buildJsonArray { parseList(raw).forEach { add(JsonPrimitive(it)) } }
        "is" -> JsonPrimitive(if (raw == "null") "NULL" else "NOT_NULL")
        else -> raw.toBooleanStrictOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(raw)
    }

    private fun selection(table: Table, requested: String?): String {
        if (requested == null || requested == "*") return table.fields
        val scalar = requested.substringBefore("external_groups(").trimEnd(',')
            .split(',').filter(String::isNotBlank).joinToString(" ") { graphqlName(it) }
        val externalGroup = if (requested.contains("external_groups(")) " externalGroup { ${TABLES.getValue("external_groups").fields} }" else ""
        return scalar + externalGroup
    }

    private fun records(root: JsonObject): String {
        val values = root["records"]?.jsonArray.orEmpty().map(::toDatabaseNames)
        return json.encodeToString(JsonArray(values))
    }

    private fun requestBody(body: Any): JsonElement = when (body) {
        is String -> json.parseToJsonElement(body)
        is TextContent -> json.parseToJsonElement(body.text)
        else -> buildJsonObject {}
    }

    private fun toGraphqlNames(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.map { (key, element) ->
            graphqlName(key) to if (key in JSON_SCALAR_COLUMNS && element !is JsonPrimitive) {
                JsonPrimitive(element.toString())
            } else {
                toGraphqlNames(element)
            }
        }.toMap())
        is JsonArray -> JsonArray(value.map(::toGraphqlNames))
        else -> value
    }

    private fun toDatabaseNames(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> JsonObject(value.mapKeys { databaseName(it.key) }.mapValues { toDatabaseNames(it.value) })
        is JsonArray -> JsonArray(value.map(::toDatabaseNames))
        else -> value
    }

    private fun graphqlName(name: String): String = name.trim().removePrefix("_").split('_').let { words ->
        words.first() + words.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
    }

    private fun databaseName(name: String): String = when (name) {
        "uuidId" -> "_uuid_id"
        "externalGroup" -> "external_groups"
        else -> name.replace(Regex("([A-Z])"), "_$1").lowercase()
    }

    private fun orderLiteral(value: String): String = value.split(',').joinToString(", ") { item ->
        val (column, direction) = item.split('.', limit = 2)
        val graphqlDirection = if (direction.equals("desc", ignoreCase = true)) "DescNullsLast" else "AscNullsFirst"
        "{ ${graphqlName(column)}: $graphqlDirection }"
    }

    private fun parseList(value: String): List<String> =
        value.removePrefix("(").removeSuffix(")").split(',').map { it.trim('"') }

    private enum class Method { READ, INSERT, UPDATE, DELETE }

    private data class Table(val type: String, val collection: String, val fields: String)
    private data class Rpc(val operation: String, val field: String, val arguments: List<RpcArgument> = emptyList())
    private data class RpcArgument(val graphqlName: String, val type: String)
    private data class Credentials(val accessToken: String, val apiKey: String) {
        val headers: Map<String, String>
            get() = mapOf("Authorization" to "Bearer $accessToken", "apikey" to apiKey)
    }

    private companion object {
        val CONTROL_PARAMETERS = setOf("select", "limit", "order", "on_conflict", "or")
        val JSON_SCALAR_COLUMNS = setOf("before", "after")
        val RPCS = mapOf(
            "set_user_admin" to Rpc("mutation", "setUserAdmin", listOf(RpcArgument("targetUserId", "UUID!"), RpcArgument("isAdmin", "Boolean!"))),
            "delete_user_by_id" to Rpc("mutation", "deleteUserById", listOf(RpcArgument("userId", "UUID!"))),
            "check_tenant_permission_for_user" to Rpc("query", "checkTenantPermissionForUser", listOf(RpcArgument("pUserId", "UUID!"), RpcArgument("pTenant", "String!"), RpcArgument("pRequiredPermission", "String!"))),
            "get_all_users" to Rpc("query", "getAllUsersJson"),
            "get_user_by_id" to Rpc("query", "getUserByIdJson", listOf(RpcArgument("userId", "UUID!"))),
            "search_users" to Rpc("query", "searchUsersJson", listOf(RpcArgument("searchQuery", "String!"))),
        )
        val TABLES = listOf(
            Table("AccessRequest", "accessRequestCollection", "nodeId uuidId tenantName externalGroupId groupId requestedPermission status requestedBy reviewedBy requestedAt reviewedAt reviewerNote id"),
            Table("AsanaProjectGroups", "asanaProjectGroupsCollection", "nodeId id gid"),
            Table("AsanaProjectMemberships", "asanaProjectMembershipsCollection", "nodeId id externalGroupId groupId permission syncStatus"),
            Table("AuditEvents", "auditEventsCollection", "nodeId id actorId eventType targetType targetId before after occurredAt"),
            Table("DiscordOrgGroups", "discordOrgGroupsCollection", "nodeId id guildId guildName"),
            Table("DiscordOrgMemberships", "discordOrgMembershipsCollection", "nodeId id externalGroupId groupId permission syncStatus"),
            Table("DiscordServerRoleGroup", "discordServerRoleGroupCollection", "nodeId uuidId serverId roleId roleName externalGroupId id"),
            Table("DiscordServerRoleMemberships", "discordServerRoleMembershipsCollection", "nodeId id externalGroupId groupId permission syncStatus"),
            Table("ExternalGroupAccess", "externalGroupAccessCollection", "nodeId uuidId policyType groupId createdAt externalGroupId permission syncStatus id"),
            Table("ExternalGroup", "externalGroupCollection", "nodeId uuidId groupType tenantName externalId name createdAt requestable id"),
            Table("ExternalIdentity", "externalIdentityCollection", "nodeId uuidId provider externalUserId externalUsername verifiedAt createdAt personId id"),
            Table("GithubOrgGroups", "githubOrgGroupsCollection", "nodeId id org"),
            Table("GithubOrgMemberships", "githubOrgMembershipsCollection", "nodeId id externalGroupId groupId permission syncStatus"),
            Table("GithubTeamGroups", "githubTeamGroupsCollection", "nodeId id org slug"),
            Table("GithubTeamMemberships", "githubTeamMembershipsCollection", "nodeId id externalGroupId groupId permission syncStatus"),
            Table("GoogleOrgGroups", "googleOrgGroupsCollection", "nodeId id domain"),
            Table("GoogleOrgMemberships", "googleOrgMembershipsCollection", "nodeId id externalGroupId groupId permission syncStatus"),
            Table("Group", "groupCollection", "nodeId uuidId name description createdBy createdAt updatedAt status id"),
            Table("GroupMember", "groupMemberCollection", "nodeId uuidId groupId joinedAt personId id"),
            Table("ImportRequest", "importRequestCollection", "nodeId uuidId tenantName teamSlug teamName org groupName status requestedBy reviewedBy requestedAt reviewedAt reviewerNote resultGroupId resultImported resultAlreadyMember id"),
            Table("OnboardingRequest", "onboardingRequestCollection", "nodeId uuidId personId status githubUsername githubUserId discordUsername discordUserId googleEmail submittedAt reviewedBy reviewedAt reviewerNote createdAt requiresApproval notificationEmail id"),
            Table("Person", "personCollection", "nodeId uuidId displayName email authUserId createdAt id"),
            Table("SyncJob", "syncJobCollection", "nodeId uuidId externalGroupId groupType tenantName action status attemptCount nextRetryAt lastError planSummary createdAt completedAt id"),
            Table("TenantAsset", "tenantAssetCollection", "nodeId uuidId tenantName createdAt id"),
            Table("TenantAssetPolicy", "tenantAssetPolicyCollection", "nodeId uuidId tenantAssetId groupId permission createdAt id"),
        ).associateBy { table -> table.collection.removeSuffix("Collection").replace(Regex("([A-Z])"), "_$1").lowercase() + "s" }
            .toMutableMap().apply {
                put("asana_project_groups", values.first { it.type == "AsanaProjectGroups" })
                put("asana_project_memberships", values.first { it.type == "AsanaProjectMemberships" })
                put("audit_events", values.first { it.type == "AuditEvents" })
                put("discord_org_groups", values.first { it.type == "DiscordOrgGroups" })
                put("discord_org_memberships", values.first { it.type == "DiscordOrgMemberships" })
                put("discord_server_role_memberships", values.first { it.type == "DiscordServerRoleMemberships" })
                put("groups", values.first { it.type == "Group" })
                put("persons", values.first { it.type == "Person" })
                put("external_groups", values.first { it.type == "ExternalGroup" })
                put("external_identities", values.first { it.type == "ExternalIdentity" })
                put("tenant_asset_policies", values.first { it.type == "TenantAssetPolicy" })
                put("external_group_accesses", values.first { it.type == "ExternalGroupAccess" })
                put("discord_server_role_groups", values.first { it.type == "DiscordServerRoleGroup" })
                put("github_org_groups", values.first { it.type == "GithubOrgGroups" })
                put("github_org_memberships", values.first { it.type == "GithubOrgMemberships" })
                put("github_team_groups", values.first { it.type == "GithubTeamGroups" })
                put("github_team_memberships", values.first { it.type == "GithubTeamMemberships" })
                put("google_org_groups", values.first { it.type == "GoogleOrgGroups" })
                put("google_org_memberships", values.first { it.type == "GoogleOrgMemberships" })
            }
    }
}

internal data class DatabaseResponse(val status: HttpStatusCode, private val body: String) {
    suspend fun bodyAsText(): String = body
}
