package com.example

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import javax.sql.DataSource

private val logger = org.slf4j.LoggerFactory.getLogger("DatabaseConfig")

/**
 * Holds the JDBC DataSource and provides a jOOQ DSLContext.
 *
 * The DataSource is initialized lazily so that credentials are read from env
 * vars at first use (after CRaC restore), not at Koin module load time (during
 * checkpoint). This keeps live credentials out of the checkpoint image.
 *
 * If DATABASE_URL is set it takes precedence. Otherwise the Supabase project ID
 * and password are used to construct a direct Postgres URL.
 */
class DatabaseConfig {

    val dataSource: DataSource by lazy { buildDataSource() }

    fun dslContext(): DSLContext = DSL.using(dataSource, SQLDialect.POSTGRES)

    fun migrate() {
        val result = Flyway.configure()
            .dataSource(dataSource)
            // Migrations are bundled in the JAR under migrations/
            .locations("classpath:migrations")
            // On a pre-existing database (no flyway_schema_history table), baseline at the
            // last-known migration so Flyway skips all existing migrations and only runs new ones.
            // Once flyway_schema_history exists this setting is ignored.
            .baselineOnMigrate(true)
            .baselineVersion("20260610000000")
            .load()
            .migrate()
        logger.info("Flyway: applied ${result.migrationsExecuted} migration(s)")
    }

    private fun buildDataSource(): HikariDataSource {
        val parsed = parseConnectionInfo()
        logger.info("Connecting to database: ${parsed.jdbcUrl.replace(Regex("password=[^&]+"), "password=***")}")
        val config = HikariConfig().apply {
            jdbcUrl = parsed.jdbcUrl
            username = parsed.user
            password = parsed.password
            driverClassName = "org.postgresql.Driver"
            maximumPoolSize = 5
            minimumIdle = 1
            connectionTimeout = 30_000
            idleTimeout = 600_000
            maxLifetime = 1_800_000
            connectionTestQuery = "SELECT 1"
        }
        return HikariDataSource(config)
    }

    data class ConnectionInfo(val jdbcUrl: String, val user: String?, val password: String?)

    private fun parseConnectionInfo(): ConnectionInfo {
        val databaseUrl = System.getenv("DATABASE_URL")
        if (!databaseUrl.isNullOrBlank()) {
            return parsePostgresUrl(databaseUrl)
        }

        val projectId = System.getenv("SUPABASE_PROJECT_ID")
        val password = System.getenv("SUPABASE_DB_PASSWORD")
        if (!projectId.isNullOrBlank() && !password.isNullOrBlank()) {
            return ConnectionInfo(
                jdbcUrl = "jdbc:postgresql://db.$projectId.supabase.co:5432/postgres?sslmode=require",
                user = "postgres",
                password = password,
            )
        }

        logger.warn("No DATABASE_URL or SUPABASE_PROJECT_ID+SUPABASE_DB_PASSWORD set — using local Supabase")
        return ConnectionInfo(
            jdbcUrl = "jdbc:postgresql://127.0.0.1:54322/postgres",
            user = "postgres",
            password = "postgres",
        )
    }

    companion object {
        /**
         * Parse a postgres:// or postgresql:// URI into JDBC URL + separate credentials.
         * Handles Supabase pooler URLs where the username contains dots
         * (e.g. postgres.projectref:password@host).
         */
        fun parsePostgresUrl(url: String): ConnectionInfo {
            if (url.startsWith("jdbc:")) {
                return ConnectionInfo(jdbcUrl = url, user = null, password = null)
            }
            val uri = java.net.URI(url.replaceFirst(Regex("^postgres://"), "postgresql://"))
            val userInfo = uri.userInfo
            val (user, password) = when {
                userInfo == null -> null to null
                ":" in userInfo -> userInfo.substringBefore(":") to userInfo.substringAfter(":")
                else -> userInfo to null
            }
            val port = if (uri.port > 0) ":${uri.port}" else ""
            val query = if (!uri.query.isNullOrBlank()) "?${uri.query}" else "?sslmode=require"
            val jdbcUrl = "jdbc:postgresql://${uri.host}$port${uri.path}$query"
            return ConnectionInfo(jdbcUrl = jdbcUrl, user = user, password = password)
        }
    }
}
