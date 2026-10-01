@file:OptIn(viaduct.apiannotations.ExperimentalApi::class)

package com.example.resolvers

import dev.viaduct.persistence.runtime.select.toFragment
import dev.viaduct.persistence.runtime.select.isEmpty

import dev.viaduct.persistence.runtime.db.DbClient
import graphql.language.AstPrinter
import graphql.language.Definition
import graphql.language.Document
import graphql.language.FragmentDefinition
import graphql.language.Selection
import graphql.language.SelectionSet as GraphqlSelectionSet
import graphql.parser.Parser
import viaduct.api.context.ResolverExecutionContext
import viaduct.api.select.SelectionSet
import viaduct.api.types.CompositeOutput
import viaduct.api.types.NodeObject
import viaduct.api.types.Query

/** Hydrates connection nodes once, even when both nodes and edges.node are selected. */
internal class ConnectionNodeHydrator(
    private val dbClient: DbClient,
) {
    suspend fun <T> hydrate(
        requests: List<NodeHydrationRequest<T>>,
        collectionField: String,
    ): Map<String, T> where T : CompositeOutput, T : NodeObject {
        val selected = requests.mapNotNull { request ->
            mergeSelections(request.context, request.selections)?.let { selections ->
                request.copy(selections = listOf(selections))
            }
        }
        val hydrated = linkedMapOf<String, T>()
        selected
            .groupBy {
                val selections = requireNotNull(it.selections.single())
                SelectionKey(selections.toFragment().document, selections.toFragment().variables)
            }
            .values
            .forEach { group ->
                val first = group.first()
                val selections = requireNotNull(first.selections.single())
                hydrated += dbClient.fetchByInternalIds(
                    ctx = first.context,
                    collectionField = collectionField,
                    ids = group.flatMap(NodeHydrationRequest<T>::ids).distinct(),
                    ownedSelections = selections,
                    requestedSelections = selections,
                )
            }
        return hydrated
    }

    private fun <T> mergeSelections(
        context: ResolverExecutionContext<out Query>,
        selections: List<SelectionSet<T>?>,
    ): SelectionSet<T>? where T : CompositeOutput {
        val nonEmpty = selections.filterNotNull().filterNot(SelectionSet<T>::isEmpty)
        if (nonEmpty.isEmpty()) return null
        if (nonEmpty.size == 1) return nonEmpty.single()

        val fragments = nonEmpty.map { it.toFragment() }
        val definitions = fragments.map { Parser().parseDocument(it.document).definitions }
        val mainDefinitions = definitions.map { defs ->
            defs.filterIsInstance<FragmentDefinition>().single { it.name == MAIN_FRAGMENT }
        }
        val typeName = nonEmpty.first().type.name
        require(mainDefinitions.all { it.typeCondition.name == typeName }) {
            "Cannot merge selections for different types: ${mainDefinitions.map { it.typeCondition.name }}"
        }

        val mergedSelections = linkedMapOf<String, Selection<*>>()
        mainDefinitions
            .flatMap { it.selectionSet.selections }
            .forEach { selection ->
                mergedSelections.putIfAbsent(AstPrinter.printAstCompact(selection), selection)
            }
        val supportDefinitions = linkedMapOf<String, Definition<*>>()
        definitions
            .flatten()
            .filterIsInstance<FragmentDefinition>()
            .filter { it.name != MAIN_FRAGMENT }
            .forEach { supportDefinitions.putIfAbsent(it.name, it) }
        val mergedMain =
            mainDefinitions.first().transform { builder ->
                builder.selectionSet(GraphqlSelectionSet.newSelectionSet(mergedSelections.values.toList()).build())
            }
        val document =
            AstPrinter.printAstCompact(
                Document.newDocument()
                    .definitions(listOf(mergedMain) + supportDefinitions.values)
                    .build(),
            )
        val variables = linkedMapOf<String, Any?>()
        fragments
            .flatMap { it.variables.entries }
            .forEach { (name, value) ->
                require(variables[name] == null || variables[name] == value) {
                    "Cannot merge selections with different values for variable '$name'"
                }
                variables[name] = value
            }

        @Suppress("UNCHECKED_CAST")
        return context.selectionsFor(nonEmpty.first().type, document, variables) as SelectionSet<T>
    }

    private data class SelectionKey(
        val document: String,
        val variables: Map<String, Any?>,
    )

    private companion object {
        const val MAIN_FRAGMENT = "Main"
    }
}

internal data class NodeHydrationRequest<T : CompositeOutput>(
    val context: ResolverExecutionContext<out Query>,
    val ids: List<String>,
    val selections: List<SelectionSet<T>?>,
)
