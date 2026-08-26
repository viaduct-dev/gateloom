package com.example

import java.sql.Connection
import java.sql.DriverManager

/**
 * Applies the access controls that cannot run inside a Flyway migration.
 * Flyway holds a lock on its history table for the duration of migrate(), so
 * ALTER TABLE on that same table must run after migrate() returns.
 */
internal fun secureFlywayHistory(connection: Connection) {
    connection.createStatement().use { statement ->
        statement.execute("REVOKE ALL ON TABLE public.flyway_schema_history FROM PUBLIC, anon, authenticated")
        statement.execute("ALTER TABLE public.flyway_schema_history ENABLE ROW LEVEL SECURITY")
        statement.execute(
            "COMMENT ON TABLE public.flyway_schema_history IS " +
                "E'@graphql({\"totally_hidden\": true})'",
        )
    }
}

/** Standalone post-migration step used by the Docker build migration runner. */
fun main() {
    val databaseUrl = System.getenv("DATABASE_URL")
        ?: error("DATABASE_URL is required")
    val connectionInfo = DatabaseConfig.parsePostgresUrl(databaseUrl)
    val user = connectionInfo.user ?: error("DATABASE_URL must include a database user")
    val password = connectionInfo.password ?: error("DATABASE_URL must include a database password")

    DriverManager.getConnection(connectionInfo.jdbcUrl, user, password).use(::secureFlywayHistory)
}
