package com.example.subtree

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.Person
import viaduct.api.grts.SyncJob
import viaduct.api.select.OutputSelectionFragment

suspend fun SubtreeClient.fetchPerson(
    ctx: ExecutionContext,
    personId: String,
    fragment: OutputSelectionFragment<Person>,
): Person = fetch(ctx, personSubtree(personId), fragment)

// persons: [Person!]! is a bare list (unlike groups: GroupCollection!), so this goes
// through fetchList rather than fetch — see SubtreeClient.fetchList's doc comment.
suspend fun SubtreeClient.fetchPersons(
    ctx: ExecutionContext,
    fragment: OutputSelectionFragment<Person>,
): List<Person> = fetchList(ctx, PERSON_LIST_SUBTREE, fragment)

suspend fun SubtreeClient.fetchSyncJob(
    ctx: ExecutionContext,
    syncJobId: String,
    fragment: OutputSelectionFragment<SyncJob>,
): SyncJob = fetch(ctx, syncJobSubtree(syncJobId), fragment)

// myExternalIdentities/personExternalIdentities: [ExternalIdentity!]! are also bare lists.
suspend fun SubtreeClient.fetchExternalIdentitiesForPerson(
    ctx: ExecutionContext,
    personId: String,
    fragment: OutputSelectionFragment<ExternalIdentity>,
): List<ExternalIdentity> = fetchList(ctx, externalIdentitiesByPersonSubtree(personId), fragment)

// pg_graphql's root query field for a table renamed to "Person"/"SyncJob"/"ExternalIdentity"
// is "personCollection"/"syncJobCollection"/"externalIdentityCollection" — the
// table-name-derived, lowerCamelCase root field pg_graphql generates for every exposed table.
private val PERSON_LIST_SUBTREE = Subtree(root = SubtreeRoot(field = "personCollection"))

// pg_graphql has no dedicated "by id" field — a single-row lookup is a personCollection query
// filtered by the real UUID primary key (uuidId, from the encode_node_ids migration's
// _uuid_id column), wrapped by SubtreeClient into the edges/node shape a single Person
// fragment expects. Same treatment as GroupSubtree.kt's groupSubtree().
private fun personSubtree(personId: String) = Subtree(
    root = SubtreeRoot(
        field = "personCollection",
        arguments = "(filter: {uuidId: {eq: \$id}})",
        variableDefinitions = "\$id: UUID!",
        variables = buildJsonObject { put("id", personId) },
        singleViaFilteredCollection = true,
    ),
)

private fun syncJobSubtree(syncJobId: String) = Subtree(
    root = SubtreeRoot(
        field = "syncJobCollection",
        arguments = "(filter: {uuidId: {eq: \$id}})",
        variableDefinitions = "\$id: UUID!",
        variables = buildJsonObject { put("id", syncJobId) },
        singleViaFilteredCollection = true,
    ),
)

// externalIdentities are always fetched scoped to a person — myExternalIdentities and
// personExternalIdentities both filter by personId rather than returning the whole table.
private fun externalIdentitiesByPersonSubtree(personId: String) = Subtree(
    root = SubtreeRoot(
        field = "externalIdentityCollection",
        arguments = "(filter: {personId: {eq: \$personId}})",
        variableDefinitions = "\$personId: UUID!",
        variables = buildJsonObject { put("personId", personId) },
    ),
)
