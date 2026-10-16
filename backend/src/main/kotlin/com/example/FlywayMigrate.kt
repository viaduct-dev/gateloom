package com.example

/**
 * Standalone migration runner called by the release job and local migration task.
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
