package com.example

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import javax.sql.DataSource

private val logger = org.slf4j.LoggerFactory.getLogger("DatabaseConfig")

/**
 * Holds the JDBC DataSource used by Flyway.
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

    fun migrate() {
        val migrationState = dataSource.connection.use { connection ->
            connection.prepareStatement(
                """
                SELECT
                    to_regclass('public.flyway_schema_history') IS NOT NULL,
                    (to_regclass('public.groups') IS NOT NULL OR to_regclass('core.groups') IS NOT NULL)
                """.trimIndent()
            ).use { statement ->
                statement.executeQuery().use { resultSet ->
                    check(resultSet.next()) { "Could not inspect database migration state" }
                    MigrationState(
                        hasFlywayHistory = resultSet.getBoolean(1),
                        hasApplicationSchema = resultSet.getBoolean(2),
                    )
                }
            }
        }

        val flywayConfiguration = Flyway.configure()
            .dataSource(dataSource)
            // Migrations are bundled in the JAR under migrations/
            .locations("classpath:migrations/core")
            .schemas("public")
            .defaultSchema("public")
            // The legacy creator repair is deliberately ordered before the
            // NOT NULL hardening migration. Existing databases that already
            // recorded the hardening migration must be able to apply that
            // repair afterward without editing migration history.
            .outOfOrder(true)
            .apply {
                if (shouldBaselineExistingSchema(
                        migrationState.hasFlywayHistory,
                        migrationState.hasApplicationSchema,
                    )
                ) {
                    logger.warn(
                        "Existing application schema has no Flyway history; baselining at 20260730000000"
                    )
                    baselineOnMigrate(true)
                    baselineVersion("20260730000000")
                } else {
                    baselineOnMigrate(false)
                }
            }

        val result = flywayConfiguration.load()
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

    internal data class MigrationState(
        val hasFlywayHistory: Boolean,
        val hasApplicationSchema: Boolean,
    )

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
        internal fun shouldBaselineExistingSchema(
            hasFlywayHistory: Boolean,
            hasApplicationSchema: Boolean,
        ): Boolean = !hasFlywayHistory && hasApplicationSchema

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
