package com.example

/**
 * Standalone migration runner called by entrypoint.sh before CRaC restore.
 * Exits 0 on success, non-zero on failure.
 */
fun main() {
    val logger = org.slf4j.LoggerFactory.getLogger("FlywayMigrate")
    try {
        DatabaseConfig().migrate()
        logger.info("Migrations complete")
    } catch (e: Exception) {
        logger.error("Migration failed: ${e.message}", e)
        System.exit(1)
    }
}
