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
            // The existing bash runner tracked applied migrations in schema_migrations.
            // Flyway uses flyway_schema_history by default — no conflict.
            .baselineOnMigrate(false)
            .load()
            .migrate()
        logger.info("Flyway: applied ${result.migrationsExecuted} migration(s)")
    }

    private fun buildDataSource(): HikariDataSource {
        val url = jdbcUrl()
        logger.info("Connecting to database: ${url.replace(Regex(":[^:@]+@"), ":***@")}")
        val config = HikariConfig().apply {
            jdbcUrl = url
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

    private fun jdbcUrl(): String {
        System.getenv("DATABASE_URL")?.let { return toJdbcUrl(it) }

        val projectId = System.getenv("SUPABASE_PROJECT_ID")
        val password = System.getenv("SUPABASE_DB_PASSWORD")

        if (!projectId.isNullOrBlank() && !password.isNullOrBlank()) {
            return "jdbc:postgresql://db.$projectId.supabase.co:5432/postgres?sslmode=require&user=postgres&password=$password"
        }

        // Local Supabase (dev/test) — no password required
        logger.warn("No DATABASE_URL or SUPABASE_PROJECT_ID+SUPABASE_DB_PASSWORD set — using local Supabase")
        return "jdbc:postgresql://127.0.0.1:54322/postgres?user=postgres&password=postgres"
    }

    companion object {
        // Convert a postgres:// URL (as used in run-migrations.sh / Render) to a jdbc: URL.
        fun toJdbcUrl(url: String): String = when {
            url.startsWith("jdbc:") -> url
            url.startsWith("postgres://") || url.startsWith("postgresql://") ->
                "jdbc:" + url.replaceFirst("postgres://", "postgresql://")
            else -> url
        }
    }
}
