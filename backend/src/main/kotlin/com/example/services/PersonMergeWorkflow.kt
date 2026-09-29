package com.example.services

import com.example.DatabaseConfig
import com.example.dbos.DbosWorkflowRuntime
import dev.viaduct.persistence.jdbc.JdbcPgGraphqlExecutor
import dev.viaduct.persistence.runtime.db.DbClient
import dev.viaduct.persistence.runtime.db.PgGraphqlDelete
import dev.viaduct.persistence.runtime.db.PgGraphqlFilter
import dev.viaduct.persistence.runtime.db.PgGraphqlObject
import dev.viaduct.persistence.runtime.db.PgGraphqlUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import viaduct.api.context.ExecutionContext
import viaduct.api.grts.ExternalIdentity
import viaduct.api.grts.GroupMember
import viaduct.api.grts.Person
import java.lang.reflect.Proxy

/** Durable, retryable database workflow for the multi-table person merge. */
class PersonMergeWorkflowRuntime(database: DatabaseConfig) : AutoCloseable {
    private val dbos = DbosWorkflowRuntime(database.dataSource, System.getenv("RENDER_GIT_COMMIT") ?: "development")
    private val client =
        DbClient(
            executor = JdbcPgGraphqlExecutor(database.dataSource),
            transactions = dbos.transactions(database.dataSource),
        )

    init {
        dbos.registerPersonMerge(PersonMergeWorkflowImpl(client)::merge)
    }

    suspend fun merge(targetPersonId: String, sourcePersonId: String) =
        withContext(Dispatchers.IO) {
            dbos.merge(targetPersonId, sourcePersonId)
        }

    override fun close() = dbos.close()
}

internal class PersonMergeWorkflowImpl(
    private val dbClient: DbClient,
) {
    fun merge(targetPersonId: String, sourcePersonId: String): Boolean =
        runBlocking {
            dbClient.transaction(EMPTY_EXECUTION_CONTEXT) {
                entity<GroupMember>().update(reassign(targetPersonId, sourcePersonId))
                entity<ExternalIdentity>().update(reassign(targetPersonId, sourcePersonId))
                entity<Person>().delete(PgGraphqlDelete(PgGraphqlFilter.eq("uuidId", sourcePersonId)))
                true
            }.value
        }

    private fun reassign(targetPersonId: String, sourcePersonId: String) =
        PgGraphqlUpdate(
            values = PgGraphqlObject.of("personId" to targetPersonId),
            filter = PgGraphqlFilter.eq("personId", sourcePersonId),
            atMost = MAX_MERGED_RECORDS,
        )

    private companion object {
        const val MAX_MERGED_RECORDS = 1_000_000

        // The JDBC workflow has no request headers. DbClient requires an ExecutionContext only
        // to evaluate its header provider, whose default ignores the argument.
        val EMPTY_EXECUTION_CONTEXT =
            Proxy.newProxyInstance(
                ExecutionContext::class.java.classLoader,
                arrayOf(ExecutionContext::class.java),
            ) { _, method, _ -> error("DBOS transaction unexpectedly requested ExecutionContext.${method.name}") }
                as ExecutionContext
    }
}
