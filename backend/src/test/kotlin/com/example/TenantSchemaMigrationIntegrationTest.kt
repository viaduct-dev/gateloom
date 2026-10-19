package com.example

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID
import org.flywaydb.core.Flyway
import org.flywaydb.core.api.MigrationVersion

/** Runs on a dedicated local cluster: the migration changes PostgREST's role configuration. */
class TenantSchemaMigrationIntegrationTest : FunSpec({
    val enabled = System.getProperty("tenant.schema.test.enabled") == "true"
    val adminUrl = System.getenv("TENANT_SCHEMA_TEST_DATABASE_URL")
        ?: "jdbc:postgresql://127.0.0.1:55326/postgres"
    val name = System.getenv("TENANT_SCHEMA_TEST_DATABASE_NAME") ?: "gateloom_tenants_${UUID.randomUUID().toString().replace("-", "")}"
    val url = adminUrl.substringBeforeLast('/') + "/$name"
    fun connect(databaseUrl: String = url) = DriverManager.getConnection(databaseUrl, "postgres", "postgres")
    fun migrate(target: String? = null) = Flyway.configure().dataSource(url, "postgres", "postgres")
        .locations("filesystem:../schema/migrations/core").outOfOrder(false)
        .apply { target?.let { target(MigrationVersion.fromVersion(it)) } }.load().migrate()

    beforeSpec {
        if (!enabled) return@beforeSpec
        require(name.matches(Regex("gateloom_tenants_[a-z0-9_]+")))
        require(adminUrl.startsWith("jdbc:postgresql://127.0.0.1:55326/")) {
            "Tenant migration regression requires the dedicated local test cluster on port 55326"
        }
        connect(adminUrl).use { db -> db.createStatement().use { it.execute("CREATE DATABASE $name") } }
        connect().use { db ->
            db.bootstrapSupabaseContract()
            db.createStatement().use {
                it.execute("CREATE SCHEMA graphql_public")
                it.execute("GRANT USAGE ON SCHEMA public, auth, graphql_public TO authenticated, service_role")
                it.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO authenticated, service_role")
            }
        }
        // Supabase installs these extension grants in its primary database; reproduce them
        // explicitly in this newly created fixture database before running as postgres.
        DriverManager.getConnection(url, "supabase_admin", "postgres").use { db -> db.createStatement().use {
            it.execute("CREATE EXTENSION pg_graphql")
            it.execute("GRANT USAGE ON SCHEMA graphql TO postgres WITH GRANT OPTION")
            it.execute("GRANT EXECUTE ON FUNCTION graphql.resolve(text,jsonb,text,jsonb) TO postgres WITH GRANT OPTION")
        } }
    }
    afterSpec {
        if (!enabled) return@afterSpec
        connect(adminUrl).use { db -> db.createStatement().use {
            it.execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname='$name'")
            it.execute("DROP DATABASE $name")
        } }
    }

    test("moves all tenants without changing rows, constraints, RLS, grants or GraphQL names") {
        if (!enabled) return@test
        migrate("20260730000000")
        val seed = connect().use { it.seedProductionData() }
        migrate("20260901000000")
        // The prerelease local workflow applied Google SQL without Flyway history.
        // Reconcile that supported state through the normal migration runner, preserving rows.
        connect().use { db -> db.createStatement().use {
            it.execute(java.nio.file.Files.readString(java.nio.file.Path.of("../schema/migrations/core/V20261012000000__google_group_membership_sync.sql")))
            it.execute("SELECT public.register_google_group('example.test','seed-provider','seed@example.test','Seed Docs')")
        } }
        migrate("20261013000000")
        val untouchedFunctions = connect().use { db ->
            db.createStatement().use {
                it.execute("CREATE FUNCTION public.unrelated_tenant_migration_probe() RETURNS text LANGUAGE sql SECURITY DEFINER SET search_path = public AS 'SELECT ''public.groups''::text'")
                it.execute("CREATE FUNCTION public.has_tenant_permission(integer) RETURNS boolean LANGUAGE sql SET search_path = public AS 'SELECT false'")
                // Explicit API-role grants must be removed as well as PUBLIC grants.
                it.execute("CREATE SCHEMA core")
                it.execute("GRANT CREATE ON SCHEMA core TO authenticated")
            }
            listOf("public.unrelated_tenant_migration_probe()", "public.has_tenant_permission(integer)", "public.search_users(text)").associateWith {
                db.value("SELECT pg_get_functiondef('$it'::regprocedure)")
            }
        }
        val functionSecurity = connect().use { db -> db.value("""
            SELECT string_agg(oid::text || ':' || proowner || ':' || prosecdef || ':' || coalesce(proacl::text,''), ',' ORDER BY oid)
            FROM pg_proc WHERE pronamespace='public'::regnamespace
        """.trimIndent()) }
        val before = connect().use { db -> HistoricalTenantTables.tableSchemas.mapValues { (table, _) -> db.tableState("public", table) } }
        migrate().migrationsExecuted shouldBe 3
        connect().use { db ->
            for ((table, schema) in HistoricalTenantTables.tableSchemas) {
                db.tableState(schema, table) shouldBe before.getValue(table)
                db.value("SELECT to_regclass('public.$table') IS NULL") shouldBe "t"
            }
            db.value("SELECT to_regclass('public.flyway_schema_history') IS NOT NULL") shouldBe "t"
            db.value("SELECT count(*) FROM google.google_org_groups WHERE email='seed@example.test'") shouldBe "1"
            db.value("SELECT prosecurity::text FROM (SELECT prosecdef AS prosecurity FROM pg_proc WHERE oid='public.gateloom_graphql(text,jsonb,text,jsonb)'::regprocedure) f") shouldBe "false"
            db.value("SELECT has_function_privilege('anon','public.gateloom_graphql(text,jsonb,text,jsonb)','EXECUTE')") shouldBe "f"
            db.value("SELECT proconfig::text FROM pg_proc WHERE oid='public.gateloom_graphql(text,jsonb,text,jsonb)'::regprocedure") shouldBe
                "{\"search_path=core, github, asana, discord, google, buffer, public, extensions, pg_temp\"}"
            db.value("SELECT has_schema_privilege('authenticated','google','CREATE')") shouldBe "f"

            for ((signature, definition) in untouchedFunctions) {
                db.value("SELECT pg_get_functiondef('$signature'::regprocedure)") shouldBe definition
            }
            db.value("""
                SELECT string_agg(oid::text || ':' || proowner || ':' || prosecdef || ':' || coalesce(proacl::text,''), ',' ORDER BY oid)
                FROM pg_proc WHERE pronamespace='public'::regnamespace AND proname <> 'gateloom_graphql'
            """.trimIndent()) shouldBe functionSecurity
            db.value("SELECT proconfig::text FROM pg_proc WHERE oid='public.has_tenant_permission(text,text)'::regprocedure") shouldBe
                "{\"search_path=pg_catalog, core, public, auth, pg_temp\"}"
            db.value("SELECT has_schema_privilege('authenticated','core','CREATE')") shouldBe "f"
            db.value("SELECT has_schema_privilege('anon','public','CREATE')") shouldBe "f"

            // Existing text-bodied functions and auth triggers must still work after the move.
            val newUser = UUID.randomUUID()
            db.createStatement().use {
                it.execute("INSERT INTO auth.users(id,email) VALUES ('$newUser','after-split@example.test')")
                it.execute("INSERT INTO core.groups(_uuid_id,name,created_by) VALUES ('${UUID.randomUUID()}','After split','$newUser')")
            }
            db.value("SELECT count(*) FROM core.persons WHERE auth_user_id='$newUser'") shouldBe "1"
            db.autoCommit = false
            try {
                db.createStatement().use { statement ->
                    statement.execute("SELECT set_config('request.jwt.claims', '{\"sub\":\"${seed.userId}\",\"role\":\"authenticated\",\"app_metadata\":{\"is_admin\":false}}', true)")
                    statement.execute("SET LOCAL ROLE authenticated")
                }
                db.value("SELECT public.is_group_member('${seed.groupId}'::uuid)") shouldBe "t"
                // pg_catalog must resolve first implicitly, without being reflected by
                // pg_graphql. Explicit pg_temp stays last to prevent relation shadowing.
                db.createStatement().use { it.execute("SAVEPOINT graphql_search_path") }
                db.value("""
                    SELECT set_config('search_path', substring(proconfig[1] FROM length('search_path=') + 1), true)
                    FROM pg_proc WHERE oid='public.gateloom_graphql(text,jsonb,text,jsonb)'::regprocedure
                """.trimIndent())
                db.value("SELECT (current_schemas(true))[1]::text") shouldBe "pg_catalog"
                db.value("SELECT 'pg_catalog' = ANY(current_schemas(false))") shouldBe "f"
                db.createStatement().use { it.execute("ROLLBACK TO SAVEPOINT graphql_search_path") }
                val query = "{ groupCollection { edges { node { id name members { edges { node { person { id } } } } } } } discordServerRoleGroupCollection(first:1) { edges { node { externalGroup { id } } } } }"
                val result = db.prepareStatement("SELECT public.gateloom_graphql(?)::text").use {
                    it.setString(1, query)
                    it.executeQuery().use { rows -> rows.next(); jacksonObjectMapper().readTree(rows.getString(1)) }
                }
                check(result["errors"] == null) { result.toString() }
                result["data"]["groupCollection"]["edges"].any { it["node"]["name"].asText() == "Production group" } shouldBe true
            } finally {
                db.rollback()
                db.autoCommit = true
            }
            // A late error must roll back writes across core and a provider schema.
            db.autoCommit = false
            try {
                db.createStatement().use { it.execute("UPDATE core.groups SET name='must roll back' WHERE _uuid_id='${seed.groupId}'") }
                var failed = false
                try {
                    db.createStatement().use { it.execute("INSERT INTO google.google_org_groups(id,domain) VALUES ('${UUID.randomUUID()}','invalid.example')") }
                } catch (failure: java.sql.SQLException) { failed = true }
                failed shouldBe true
            } finally {
                db.rollback()
                db.autoCommit = true
            }
            db.value("SELECT name FROM core.groups WHERE _uuid_id='${seed.groupId}'") shouldBe "Production group"
            db.createStatement().use { it.execute("INSERT INTO core.tenant_asset_policies(tenant_asset_id,group_id,permission) SELECT _uuid_id,'${seed.groupId}','EDITOR' FROM core.tenant_assets WHERE tenant_name='google'") }

        }
        val httpUrl = System.getenv("TENANT_SCHEMA_HTTP_URL")
        if (httpUrl != null) {
            require(httpUrl == "http://127.0.0.1:55325")
            val http = java.net.http.HttpClient.newHttpClient()
            fun token(subject: UUID) = com.auth0.jwt.JWT.create().withSubject(subject.toString())
                .withClaim("role", "authenticated").sign(com.auth0.jwt.algorithms.Algorithm.HMAC256(
                    "gateloom-tenant-schema-test-secret-32-characters"))
            fun request(path: String, jwt: String, body: String? = null, schema: String? = null): java.net.http.HttpResponse<String> {
                val builder = java.net.http.HttpRequest.newBuilder(java.net.URI.create(httpUrl + path))
                    .header("Authorization", "Bearer $jwt").header("Content-Type", "application/json")
                    .timeout(java.time.Duration.ofSeconds(10))
                if (schema != null) builder.header("Accept-Profile", schema)
                if (body != null) builder.POST(java.net.http.HttpRequest.BodyPublishers.ofString(body))
                var response = http.send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
                // The fixture server may be reconnecting after this disposable database is recreated.
                var attempts = 0
                while (response.statusCode() == 503 && attempts++ < 80) {
                    Thread.sleep(500)
                    response = http.send(builder.build(), java.net.http.HttpResponse.BodyHandlers.ofString())
                }
                return response
            }
            val mapper = jacksonObjectMapper()
            val body = mapper.writeValueAsString(mapOf("query" to "{ groupCollection { edges { node { name members { edges { node { person { id } } } } } } } }"))
            val response = request("/rpc/gateloom_graphql", token(seed.userId), body)
            check(response.statusCode() == 200) { response.body() }
            val result = mapper.readTree(response.body())
            check(result["errors"] == null) { result.toString() }
            result["data"]["groupCollection"]["edges"].size() shouldBe 1
            val denied = request("/rpc/gateloom_graphql", token(UUID.randomUUID()), body)
            check(denied.statusCode() == 200) { denied.body() }
            mapper.readTree(denied.body())["data"]["groupCollection"]["edges"].size() shouldBe 0
            val rest = request("/groups?select=name", token(seed.userId), schema = "core")
            check(rest.statusCode() == 200) { rest.body() }
            mapper.readTree(rest.body()).size() shouldBe 1
            val registration = request("/rpc/register_google_group", token(seed.userId), mapper.writeValueAsString(mapOf(
                "p_domain" to "example.test", "p_provider_group_id" to "http-provider",
                "p_email" to "http@example.test", "p_name" to "HTTP Docs")))
            check(registration.statusCode() == 200) { registration.body() }
            val asset = mapper.readTree(registration.body()).asText()
            val mapping = request("/rpc/create_google_group_membership", token(seed.userId), mapper.writeValueAsString(mapOf(
                "p_external_group_id" to asset, "p_group_id" to seed.groupId.toString())))
            check(mapping.statusCode() == 200) { mapping.body() }
            connect().use { db ->
                db.value("SELECT count(*) FROM google.google_org_memberships m JOIN core.external_group_accesses a ON a._uuid_id=m.id WHERE m.external_group_id='$asset'") shouldBe "1"
            }

        }
        migrate().migrationsExecuted shouldBe 0
    }
})

private fun Connection.value(sql: String): String = createStatement().use { statement ->
    statement.executeQuery(sql).use { rows -> check(rows.next()); rows.getString(1) }
}

private fun Connection.tableState(schema: String, table: String): List<String> = listOf(
    value("SELECT '$schema.$table'::regclass::oid::text"),
    value("SELECT count(*)::text FROM $schema.$table"),
    value("SELECT relrowsecurity::text || ':' || coalesce(relacl::text,'') FROM pg_class WHERE oid='$schema.$table'::regclass"),
    value("SELECT string_agg(oid::text,',' ORDER BY oid) FROM pg_constraint WHERE conrelid='$schema.$table'::regclass").orEmpty(),
)
