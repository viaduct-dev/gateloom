package com.example

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain as shouldContainElement
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.Base64
import java.util.UUID
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.MigrationVersion

class ProductionSchemaUpgradeIntegrationTest : FunSpec({
    val enabled = System.getProperty("production.schema.upgrade.test.enabled") == "true"
    val productionVersion = "20260730000000"
    val firstUpgradeVersion = "20260807000000"
    val finalUpgradeVersion = "20260929000000"
    val databaseUser = System.getenv("MIGRATION_UPGRADE_DATABASE_USER") ?: "postgres"
    val databasePassword = System.getenv("MIGRATION_UPGRADE_DATABASE_PASSWORD") ?: "postgres"
    val adminJdbcUrl = System.getenv("MIGRATION_UPGRADE_DATABASE_URL")
        ?: "jdbc:postgresql://127.0.0.1:54322/postgres"
    val migrationDirectory = Path.of(
        System.getenv("MIGRATION_UPGRADE_MIGRATIONS_DIR")
            ?: "../schema/migrations/core"
    ).toAbsolutePath().normalize()
    val databaseName = System.getenv("MIGRATION_UPGRADE_DATABASE_NAME")
        ?: "gateloom_upgrade_${UUID.randomUUID().toString().replace("-", "")}"
    val fromScratchDatabaseName = "gateloom_scratch_${UUID.randomUUID().toString().replace("-", "")}"
    val keepDatabase = System.getenv("MIGRATION_UPGRADE_KEEP_DATABASE") == "true"
    val scratchJdbcUrl = adminJdbcUrl.withDatabase(databaseName)
    val fromScratchJdbcUrl = adminJdbcUrl.withDatabase(fromScratchDatabaseName)
    val objectMapper = jacksonObjectMapper()

    beforeSpec {
        if (!enabled) return@beforeSpec

        require(
            adminJdbcUrl.startsWith("jdbc:postgresql://127.0.0.1:") ||
                adminJdbcUrl.startsWith("jdbc:postgresql://localhost:")
        ) {
            "Production schema upgrade tests only run against local PostgreSQL"
        }
        require(databaseName.matches(Regex("[a-z0-9_]+"))) {
            "Unsafe migration test database name: $databaseName"
        }
        val migrationNames = migrationDirectory.toFile().listFiles()
            ?.map { it.name }
            ?.toSet()
            ?: error("Migration directory does not exist: $migrationDirectory")
        require(migrationNames.any { it.startsWith("V${productionVersion}__") }) {
            "Migration directory must contain the production baseline V$productionVersion"
        }
        require(migrationNames.any { it.startsWith("V${firstUpgradeVersion}__") })
        require(migrationNames.any { it.startsWith("V${finalUpgradeVersion}__") })

        DriverManager.getConnection(adminJdbcUrl, databaseUser, databasePassword).use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("""CREATE DATABASE "$databaseName"""")
                statement.execute("""CREATE DATABASE "$fromScratchDatabaseName"""")
            }
        }
        DriverManager.getConnection(scratchJdbcUrl, databaseUser, databasePassword).use {
            it.bootstrapSupabaseContract()
        }
        DriverManager.getConnection(fromScratchJdbcUrl, databaseUser, databasePassword).use {
            it.bootstrapSupabaseContract()
        }
    }

    afterSpec {
        if (!enabled || keepDatabase) return@afterSpec

        DriverManager.getConnection(adminJdbcUrl, databaseUser, databasePassword).use { connection ->
            for (name in listOf(databaseName, fromScratchDatabaseName)) {
                connection.prepareStatement(
                    """
                    SELECT pg_terminate_backend(pid)
                    FROM pg_stat_activity
                    WHERE datname = ? AND pid <> pg_backend_pid()
                    """.trimIndent()
                ).use {
                    it.setString(1, name)
                    it.execute()
                }
                connection.createStatement().use {
                    it.execute("""DROP DATABASE IF EXISTS "$name"""")
                }
            }
        }
    }

    test("migrates a fresh schema through the latest migration") {
        if (!enabled) return@test

        val flyway = Flyway.configure()
            .dataSource(fromScratchJdbcUrl, databaseUser, databasePassword)
            .locations("filesystem:$migrationDirectory")
            .outOfOrder(false)
            .load()
        val expectedMigrations = migrationDirectory.toFile()
            .listFiles()
            ?.count { it.isFile && it.name.endsWith(".sql") }
            ?: error("Could not enumerate migrations in $migrationDirectory")

        val result = flyway.migrate()
        result.migrationsExecuted shouldBe expectedMigrations
        result.targetSchemaVersion shouldBe finalUpgradeVersion

        DriverManager.getConnection(fromScratchJdbcUrl, databaseUser, databasePassword).use { connection ->
            connection.scalar(
                "SELECT has_table_privilege('anon', 'public.flyway_schema_history', 'SELECT')::text"
            ) shouldBe "false"
            connection.scalar(
                "SELECT has_table_privilege('authenticated', 'public.flyway_schema_history', 'SELECT')::text"
            ) shouldBe "false"
            connection.scalar(
                "SELECT obj_description('public.flyway_schema_history'::regclass)"
            ) shouldContain "totally_hidden"
        }
    }

    test("upgrades the production schema without losing data or GraphQL relationships") {
        if (!enabled) return@test

        val productionFlyway = Flyway.configure()
            .dataSource(scratchJdbcUrl, databaseUser, databasePassword)
            .locations("filesystem:$migrationDirectory")
            .outOfOrder(false)
            .target(MigrationVersion.fromVersion(productionVersion))
            .load()
        productionFlyway.migrate()
        productionFlyway.info().current()!!.version.version shouldBe productionVersion

        val seed = DriverManager.getConnection(
            scratchJdbcUrl,
            databaseUser,
            databasePassword,
        ).use { it.seedProductionData() }

        DriverManager.getConnection(scratchJdbcUrl, databaseUser, databasePassword).use { connection ->
            connection.createStatement().use {
                it.execute("CREATE TABLE public.schema_migrations (version text PRIMARY KEY)")
                it.execute("GRANT ALL ON TABLE public.schema_migrations TO anon, authenticated")
            }
        }

        val upgradeResult = Flyway.configure()
            .dataSource(scratchJdbcUrl, databaseUser, databasePassword)
            .locations("filesystem:$migrationDirectory")
            .outOfOrder(false)
            .load()
            .migrate()
        // The four db/node migrations, Flyway-history security, access-request
        // group visibility, legacy creator repair, schema-backed integrity/RLS
        // hardening, the parent UPDATE RLS policy, group ownership actions, and the
        // discord_server_role_groups external_group_id split, GraphQL user
        // queries, and restoration of group relationship names apply after the baseline.
        upgradeResult.migrationsExecuted shouldBe 14
        upgradeResult.targetSchemaVersion shouldBe finalUpgradeVersion

        DriverManager.getConnection(scratchJdbcUrl, databaseUser, databasePassword).use { connection ->
            connection.scalar(
                "SELECT has_table_privilege('anon', 'public.flyway_schema_history', 'SELECT')::text"
            ) shouldBe "false"
            connection.scalar(
                "SELECT has_table_privilege('authenticated', 'public.flyway_schema_history', 'SELECT')::text"
            ) shouldBe "false"
            connection.scalar(
                "SELECT obj_description('public.flyway_schema_history'::regclass)"
            ) shouldContain "totally_hidden"
            connection.scalar(
                "SELECT has_table_privilege('anon', 'public.schema_migrations', 'SELECT')::text"
            ) shouldBe "false"
            connection.scalar(
                "SELECT has_table_privilege('authenticated', 'public.schema_migrations', 'SELECT')::text"
            ) shouldBe "false"
            connection.scalar(
                "SELECT relrowsecurity::text FROM pg_class WHERE oid = 'public.schema_migrations'::regclass"
            ) shouldBe "true"
            connection.scalar(
                "SELECT obj_description('public.schema_migrations'::regclass)"
            ) shouldContain "totally_hidden"
            connection.columnType("persons", "_uuid_id") shouldBe "uuid"
            connection.columnType("persons", "id") shouldBe "text"
            connection.columnType("sync_jobs", "_uuid_id") shouldBe "uuid"
            connection.columnType("sync_jobs", "id") shouldBe "text"
            connection.columnType("external_identities", "_uuid_id") shouldBe "uuid"
            connection.columnType("external_identities", "id") shouldBe "text"
            connection.columnType("external_groups", "_uuid_id") shouldBe "uuid"
            connection.columnType("external_groups", "id") shouldBe "text"
            listOf(
                "access_requests",
                "group_members",
                "import_requests",
                "onboarding_requests",
                "tenant_assets",
                "tenant_asset_policies",
            ).forEach { tableName ->
                connection.columnType(tableName, "_uuid_id") shouldBe "uuid"
                connection.columnType(tableName, "id") shouldBe "text"
                connection.columnNullable(tableName, "id") shouldBe "NO"
            }
            connection.columnNullable("groups", "id") shouldBe "NO"
            connection.columnNullable("persons", "id") shouldBe "NO"
            connection.columnNullable("sync_jobs", "id") shouldBe "NO"
            connection.columnNullable("external_identities", "id") shouldBe "NO"
            connection.columnNullable("external_groups", "id") shouldBe "NO"

            connection.scalar(
                "SELECT id FROM public.persons WHERE _uuid_id = '${seed.personId}'"
            ) shouldBe globalId("Person", seed.personId)
            connection.scalar(
                "SELECT id FROM public.sync_jobs WHERE _uuid_id = '${seed.syncJobId}'"
            ) shouldBe globalId("SyncJob", seed.syncJobId)
            connection.scalar(
                "SELECT id FROM public.external_identities WHERE _uuid_id = '${seed.identityId}'"
            ) shouldBe globalId("ExternalIdentity", seed.identityId)
            connection.scalar(
                "SELECT id FROM public.external_groups WHERE _uuid_id = '${seed.externalGroupId}'"
            ) shouldBe globalId("ExternalGroup", seed.externalGroupId)
            connection.scalar(
                "SELECT created_by::text FROM public.groups WHERE _uuid_id = '${seed.groupId}'"
            ) shouldBe seed.userId.toString()
            connection.scalar(
                "SELECT id FROM public.access_requests WHERE _uuid_id = '${seed.accessRequestId}'"
            ) shouldBe globalId("AccessRequest", seed.accessRequestId)
            connection.scalar(
                "SELECT id FROM public.group_members WHERE _uuid_id = '${seed.groupMemberId}'"
            ) shouldBe globalId("GroupMember", seed.groupMemberId)
            connection.scalar(
                "SELECT id FROM public.import_requests WHERE _uuid_id = '${seed.importRequestId}'"
            ) shouldBe globalId("ImportRequest", seed.importRequestId)
            connection.scalar(
                "SELECT id FROM public.onboarding_requests WHERE _uuid_id = '${seed.onboardingId}'"
            ) shouldBe globalId("OnboardingRequest", seed.onboardingId)
            connection.scalar(
                "SELECT id FROM public.tenant_assets WHERE _uuid_id = '${seed.tenantAssetId}'"
            ) shouldBe globalId("TenantAsset", seed.tenantAssetId)
            connection.scalar(
                "SELECT id FROM public.tenant_asset_policies WHERE _uuid_id = '${seed.tenantAssetPolicyId}'"
            ) shouldBe globalId("TenantAssetPolicy", seed.tenantAssetPolicyId)
            connection.scalar(
                """
                SELECT count(*)::text
                FROM pg_constraint
                WHERE conrelid = 'public.sync_jobs'::regclass
                  AND conname = 'sync_jobs_external_group_id_fkey'
                """.trimIndent()
            ) shouldBe "1"
            connection.localModelForeignKeys() shouldBe setOf(
                "access_requests.external_group_id->external_groups._uuid_id",
                "access_requests.group_id->groups._uuid_id",
                "external_group_accesses.external_group_id->external_groups._uuid_id",
                "external_group_accesses.group_id->groups._uuid_id",
                "external_identities.person_id->persons._uuid_id",
                "group_members.group_id->groups._uuid_id",
                "group_members.person_id->persons._uuid_id",
                "import_requests.result_group_id->groups._uuid_id",
                "onboarding_requests.person_id->persons._uuid_id",
                "sync_jobs.external_group_id->external_groups._uuid_id",
                "tenant_asset_policies.group_id->groups._uuid_id",
                "tenant_asset_policies.tenant_asset_id->tenant_assets._uuid_id",
            )

            connection.scalar(
                """
                SELECT count(*)::text
                FROM public.group_members
                WHERE group_id = '${seed.groupId}' AND person_id = '${seed.personId}'
                """.trimIndent()
            ) shouldBe "1"
            connection.scalar(
                "SELECT person_id::text FROM public.onboarding_requests WHERE _uuid_id = '${seed.onboardingId}'"
            ) shouldBe seed.personId.toString()
            connection.scalar(
                "SELECT person_id::text FROM public.external_identities WHERE _uuid_id = '${seed.identityId}'"
            ) shouldBe seed.personId.toString()

            connection.createStatement().use {
                it.execute(
                    """
                    SELECT set_config(
                      'request.jwt.claims',
                      '{"sub":"${seed.userId}","role":"authenticated","app_metadata":{"is_admin":false}}',
                      false
                    )
                    """.trimIndent()
                )
            }
            connection.scalar(
                "SELECT public.is_group_member('${seed.groupId}'::uuid)::text"
            ) shouldBe "true"
            connection.scalar(
                "SELECT public.has_tenant_permission('default', 'EDITOR')::text"
            ) shouldBe "true"
            connection.scalar(
                """
                SELECT public.check_tenant_permission_for_user(
                  '${seed.userId}'::uuid,
                  'default',
                  'EDITOR'
                )::text
                """.trimIndent()
            ) shouldBe "true"

            // The checks above intentionally run with a simulated JWT. Clear it
            // before exercising a direct JDBC/bootstrap write.
            connection.createStatement().use {
                it.execute("SELECT set_config('request.jwt.claims', '', false)")
            }

            val postUpgradeUserId = UUID.fromString("00000000-0000-0000-0000-000000000003")
            val postUpgradeGroupId = UUID.fromString("10000000-0000-0000-0000-000000000002")
            connection.createStatement().use { statement ->
                statement.execute(
                    """
                    INSERT INTO auth.users (id, email)
                    VALUES ('$postUpgradeUserId', 'post-upgrade@example.test')
                    """.trimIndent()
                )
                statement.execute(
                    """
                    INSERT INTO public.groups (_uuid_id, name, created_by)
                    VALUES ('$postUpgradeGroupId', 'Post-upgrade group', '$postUpgradeUserId')
                    """.trimIndent()
                )
            }
            connection.scalar(
                """
                SELECT count(*)::text
                FROM public.group_members gm
                JOIN public.persons p ON p._uuid_id = gm.person_id
                WHERE gm.group_id = '$postUpgradeGroupId'
                  AND p.auth_user_id = '$postUpgradeUserId'
                """.trimIndent()
            ) shouldBe "1"

            connection.scalar(
                """
                SELECT qual
                FROM pg_policies
                WHERE schemaname = 'public'
                  AND tablename = 'external_identities'
                  AND policyname = 'Users can view own external identities'
                """.trimIndent()
            ) shouldContain "_uuid_id"
            connection.scalar(
                """
                SELECT qual
                FROM pg_policies
                WHERE schemaname = 'public'
                  AND tablename = 'onboarding_requests'
                  AND policyname = 'onboarding_requests_own'
                """.trimIndent()
            ) shouldContain "_uuid_id"

            val graphQL = connection.scalar(
                """
                SELECT graphql.resolve(
                  ${'$'}${'$'}
                  {
                    groupCollection {
                      edges {
                        node {
                          id
                          name
                          members {
                            edges {
                              node {
                                id
                                person { id displayName }
                              }
                            }
                          }
                        }
                      }
                    }
                    accessRequestCollection {
                      edges { node { id externalGroup { id } group { id } } }
                    }
                    externalGroupAccessCollection {
                      edges { node { id externalGroup { id } group { id } } }
                    }
                    importRequestCollection {
                      edges { node { id resultGroup { id } } }
                    }
                    onboardingRequestCollection {
                      edges { node { id person { id } } }
                    }
                    syncJobCollection {
                      edges { node { id status externalGroup { id name } } }
                    }
                    externalIdentityCollection {
                      edges { node { id externalUsername person { id displayName } } }
                    }
                    tenantAssetCollection {
                      edges {
                        node {
                          id
                          tenantName
                          policies {
                            edges {
                              node {
                                id
                                group { id }
                                tenantAsset { id }
                              }
                            }
                          }
                        }
                      }
                    }
                    tenantAssetPolicyCollection {
                      edges { node { id group { id } tenantAsset { id } } }
                    }
                  }
                  ${'$'}${'$'}
                )::text
                """.trimIndent()
            )
            val response = objectMapper.readTree(graphQL)
            response["errors"]?.toString() shouldBe null
            val group = response["data"]["groupCollection"]["edges"]
                .map { it["node"] }
                .single { it["name"].asText() == "Production group" }
            group["id"].asText() shouldBe globalId("Group", seed.groupId)
            val people = group["members"]["edges"].map { it["node"]["person"] }
            people.map { it["id"].asText() } shouldContainElement globalId("Person", seed.personId)
            group["members"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("GroupMember", seed.groupMemberId)
            response["data"]["accessRequestCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("AccessRequest", seed.accessRequestId)
            response["data"]["externalGroupAccessCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("ExternalGroupAccess", seed.externalGroupAccessId)
            response["data"]["importRequestCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("ImportRequest", seed.importRequestId)
            response["data"]["onboardingRequestCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("OnboardingRequest", seed.onboardingId)
            response["data"]["syncJobCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement globalId("SyncJob", seed.syncJobId)
            response["data"]["syncJobCollection"]["edges"]
                .map { it["node"]["externalGroup"]["id"].asText() } shouldContainElement
                globalId("ExternalGroup", seed.externalGroupId)
            response["data"]["externalIdentityCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("ExternalIdentity", seed.identityId)
            response["data"]["externalIdentityCollection"]["edges"]
                .map { it["node"]["person"]["id"].asText() } shouldContainElement
                globalId("Person", seed.personId)
            val tenantAsset = response["data"]["tenantAssetCollection"]["edges"]
                .map { it["node"] }
                .single { it["tenantName"].asText() == "default" }
            tenantAsset["id"].asText() shouldBe globalId("TenantAsset", seed.tenantAssetId)
            tenantAsset["policies"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("TenantAssetPolicy", seed.tenantAssetPolicyId)
            response["data"]["tenantAssetPolicyCollection"]["edges"]
                .map { it["node"]["id"].asText() } shouldContainElement
                globalId("TenantAssetPolicy", seed.tenantAssetPolicyId)

            // Group-owned rows are removed by schema-backed FK actions in the
            // same transaction as the parent DELETE. Import history survives,
            // with its nullable result reference cleared.
            connection.createStatement().use { statement ->
                statement.execute("DELETE FROM public.groups WHERE _uuid_id = '${seed.groupId}'")
            }
            connection.scalar(
                "SELECT count(*)::text FROM public.group_members WHERE group_id = '${seed.groupId}'"
            ) shouldBe "0"
            connection.scalar(
                "SELECT count(*)::text FROM public.access_requests WHERE group_id = '${seed.groupId}'"
            ) shouldBe "0"
            connection.scalar(
                "SELECT count(*)::text FROM public.external_group_accesses WHERE group_id = '${seed.groupId}'"
            ) shouldBe "0"
            connection.scalar(
                "SELECT count(*)::text FROM public.tenant_asset_policies WHERE group_id = '${seed.groupId}'"
            ) shouldBe "0"
            connection.scalar(
                "SELECT CASE WHEN result_group_id IS NULL THEN 'true' ELSE 'false' END " +
                    "FROM public.import_requests WHERE _uuid_id = '${seed.importRequestId}'"
            ) shouldBe "true"
        }
    }
})

internal data class ProductionSeed(
    val userId: UUID,
    val personId: UUID,
    val groupId: UUID,
    val groupMemberId: UUID,
    val externalGroupId: UUID,
    val externalGroupAccessId: UUID,
    val syncJobId: UUID,
    val identityId: UUID,
    val tenantAssetId: UUID,
    val tenantAssetPolicyId: UUID,
    val accessRequestId: UUID,
    val importRequestId: UUID,
    val onboardingId: UUID,
)

internal fun Connection.bootstrapSupabaseContract() {
    createStatement().use { statement ->
        statement.execute("CREATE EXTENSION IF NOT EXISTS pgcrypto")
        statement.execute("CREATE SCHEMA auth")
        statement.execute(
            """
            CREATE FUNCTION auth.jwt() RETURNS jsonb
            LANGUAGE sql STABLE
            AS ${'$'}$
              SELECT COALESCE(
                NULLIF(current_setting('request.jwt.claims', true), ''),
                '{}'
              )::jsonb
            ${'$'}$
            """.trimIndent()
        )
        statement.execute(
            """
            CREATE FUNCTION auth.uid() RETURNS uuid
            LANGUAGE sql STABLE
            AS ${'$'}$
              SELECT (NULLIF(current_setting('request.jwt.claims', true), '')::jsonb ->> 'sub')::uuid
            ${'$'}$
            """.trimIndent()
        )
        statement.execute(
            """
            CREATE TABLE auth.users (
              id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
              email varchar(255),
              raw_app_meta_data jsonb NOT NULL DEFAULT '{}'::jsonb,
              created_at timestamptz NOT NULL DEFAULT now()
            )
            """.trimIndent()
        )
        statement.execute(
            """
            CREATE TABLE auth.identities (
              id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
              provider_id text NOT NULL,
              user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
              identity_data jsonb NOT NULL,
              provider text NOT NULL,
              created_at timestamptz DEFAULT now(),
              updated_at timestamptz DEFAULT now(),
              UNIQUE (provider_id, provider)
            )
            """.trimIndent()
        )
    }
}

internal fun Connection.seedProductionData(): ProductionSeed {
    val adminId = UUID.fromString("00000000-0000-0000-0000-000000000001")
    val userId = UUID.fromString("00000000-0000-0000-0000-000000000002")
    val groupId = UUID.fromString("10000000-0000-0000-0000-000000000001")
    val externalGroupId = UUID.fromString("20000000-0000-0000-0000-000000000001")
    val syncJobId = UUID.fromString("30000000-0000-0000-0000-000000000001")
    val identityId = UUID.fromString("40000000-0000-0000-0000-000000000001")
    val onboardingId = UUID.fromString("50000000-0000-0000-0000-000000000001")
    val groupMemberId = UUID.fromString("60000000-0000-0000-0000-000000000001")
    val tenantAssetPolicyId = UUID.fromString("70000000-0000-0000-0000-000000000001")
    val accessRequestId = UUID.fromString("80000000-0000-0000-0000-000000000001")
    val importRequestId = UUID.fromString("90000000-0000-0000-0000-000000000001")
    val externalGroupAccessId = UUID.fromString("a0000000-0000-0000-0000-000000000001")

    createStatement().use { statement ->
        statement.execute(
            """
            INSERT INTO auth.users (id, email)
            VALUES
              ('$adminId', 'admin@example.test'),
              ('$userId', 'member@example.test')
            """.trimIndent()
        )
    }
    val personId = UUID.fromString(
        scalar("SELECT id::text FROM public.persons WHERE auth_user_id = '$userId'")
    )
    val tenantAssetId = UUID.fromString(
        scalar("SELECT id::text FROM public.tenant_assets WHERE tenant_name = 'default'")
    )

    createStatement().use { statement ->
        statement.execute(
            """
            UPDATE public.persons
            SET display_name = 'Production member', email = 'member@example.test'
            WHERE id = '$personId'
            """.trimIndent()
        )
        statement.execute(
            """
            -- The historical schema declared this column NOT NULL even though
            -- the old creator FK used ON DELETE SET NULL. Drop the constraint
            -- only in this fixture so the upgrade test can reproduce the
            -- legacy row that the repair migration must handle.
            ALTER TABLE public.groups ALTER COLUMN created_by DROP NOT NULL
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.groups (_uuid_id, name, description, created_by)
            VALUES ('$groupId', 'Production group', 'Seeded before schema conversion', '$adminId')
            """.trimIndent()
        )
        statement.execute(
            """
            UPDATE public.groups
            SET created_by = NULL
            WHERE _uuid_id = '$groupId'
            """.trimIndent()
        )
        statement.execute(
            """
            DELETE FROM public.group_members membership
            USING public.persons person
            WHERE membership.group_id = '$groupId'
              AND membership.person_id = person.id
              AND person.auth_user_id = '$adminId'
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.group_members (id, group_id, person_id)
            VALUES ('$groupMemberId', '$groupId', '$personId')
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.tenant_asset_policies
              (id, tenant_asset_id, group_id, permission)
            VALUES ('$tenantAssetPolicyId', '$tenantAssetId', '$groupId', 'EDITOR')
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.external_groups
              (id, group_type, tenant_name, external_id, name, requestable)
            VALUES
              ('$externalGroupId', 'GITHUB_TEAM', 'github', 'team-1', 'Production team', true)
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.external_group_accesses
              (_uuid_id, policy_type, group_id, external_group_id, permission, sync_status)
            VALUES
              ('$externalGroupAccessId', 'GITHUB_TEAM', '$groupId', '$externalGroupId', 'MEMBER', 'HEALTHY')
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.access_requests
              (id, tenant_name, external_group_id, group_id, requested_permission, requested_by)
            VALUES
              ('$accessRequestId', 'github', '$externalGroupId', '$groupId', 'MEMBER', '$userId')
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.import_requests
              (id, tenant_name, team_slug, team_name, org, group_name, requested_by, result_group_id)
            VALUES
              ('$importRequestId', 'github', 'team-1', 'Production team', 'viaduct',
               'Imported production group', '$userId', '$groupId')
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.sync_jobs
              (id, external_group_id, group_type, tenant_name, action)
            VALUES
              ('$syncJobId', '$externalGroupId', 'GITHUB_TEAM', 'github', 'PREVIEW_ASSET')
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.external_identities
              (id, person_id, provider, external_user_id, external_username, verified_at)
            VALUES
              ('$identityId', '$personId', 'github', 'github-1', 'production-member', now())
            """.trimIndent()
        )
        statement.execute(
            """
            INSERT INTO public.onboarding_requests
              (id, person_id, status, github_username)
            VALUES
              ('$onboardingId', '$personId', 'PENDING', 'production-member')
            """.trimIndent()
        )
    }

    return ProductionSeed(
        userId = userId,
        personId = personId,
        groupId = groupId,
        groupMemberId = groupMemberId,
        externalGroupId = externalGroupId,
        externalGroupAccessId = externalGroupAccessId,
        syncJobId = syncJobId,
        identityId = identityId,
        tenantAssetId = tenantAssetId,
        tenantAssetPolicyId = tenantAssetPolicyId,
        accessRequestId = accessRequestId,
        importRequestId = importRequestId,
        onboardingId = onboardingId,
    )
}

private fun Connection.columnType(tableName: String, columnName: String): String =
    scalar(
        """
        SELECT data_type
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = '$tableName'
          AND column_name = '$columnName'
        """.trimIndent()
    )

private fun Connection.columnNullable(tableName: String, columnName: String): String =
    scalar(
        """
        SELECT is_nullable
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = '$tableName'
          AND column_name = '$columnName'
        """.trimIndent()
    )

private fun Connection.scalar(sql: String): String =
    createStatement().use { statement ->
        statement.executeQuery(sql).use { result ->
            check(result.next()) { "Query returned no rows: $sql" }
            result.getString(1)
        }
    }

private fun Connection.localModelForeignKeys(): Set<String> {
    val localTables = setOf(
        "access_requests",
        "external_group_accesses",
        "external_groups",
        "external_identities",
        "groups",
        "group_members",
        "import_requests",
        "onboarding_requests",
        "persons",
        "sync_jobs",
        "tenant_assets",
        "tenant_asset_policies",
    )
    val quotedTables = localTables.joinToString { "'$it'" }
    return createStatement().use { statement ->
        statement.executeQuery(
            """
            SELECT source.relname, source_column.attname,
                   target.relname, target_column.attname
            FROM pg_constraint constraint_def
            JOIN pg_class source ON source.oid = constraint_def.conrelid
            JOIN pg_class target ON target.oid = constraint_def.confrelid
            JOIN LATERAL unnest(constraint_def.conkey, constraint_def.confkey)
              AS keys(source_attnum, target_attnum) ON true
            JOIN pg_attribute source_column
              ON source_column.attrelid = source.oid
             AND source_column.attnum = keys.source_attnum
            JOIN pg_attribute target_column
              ON target_column.attrelid = target.oid
             AND target_column.attnum = keys.target_attnum
            WHERE constraint_def.contype = 'f'
              AND source.relname IN ($quotedTables)
              AND target.relname IN ($quotedTables)
            """.trimIndent()
        ).use { result ->
            buildSet {
                while (result.next()) {
                    add(
                        "${result.getString(1)}.${result.getString(2)}->" +
                            "${result.getString(3)}.${result.getString(4)}"
                    )
                }
            }
        }
    }
}

internal fun String.withDatabase(databaseName: String): String {
    val queryIndex = indexOf('?')
    val base = if (queryIndex >= 0) substring(0, queryIndex) else this
    val query = if (queryIndex >= 0) substring(queryIndex) else ""
    return "${base.substringBeforeLast('/')}/$databaseName$query"
}

private fun globalId(typeName: String, id: UUID): String =
    Base64.getEncoder().encodeToString("$typeName:$id".toByteArray())
