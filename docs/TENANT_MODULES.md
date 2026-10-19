# Tenant modules and database schemas

Gateloom assembles independent Viaduct modules in `backend/tenants/`. Public GraphQL
fields, provider scopes, global IDs and access policies retain their existing names.
All schemas are in the same PostgreSQL database. Schema placement organizes storage;
PostgreSQL privileges and RLS continue to authorize access.

| Module | Database schema | Owns |
| --- | --- | --- |
| core | core | Shared groups, people, identities, governance, access requests and sync jobs; authentication and administration APIs |
| github | github | GitHub organization/team resolvers, provider clients, Pulumi programs and provider tables |
| asana | asana | Asana resolvers, client and provider tables |
| discord | discord | Discord resolvers, client, sync implementation and server/role tables |
| google | google | Workspace/Google Groups resolvers, clients, Pulumi programs, simulation and provider tables |
| buffer | buffer | Buffer resolvers and client; no local provider tables today |

`backend/support` is an ordinary library for shared services, request context, transports
and Pulumi workspace configuration. Tenant modules depend on support, never on another
tenant module. The application composes the modules, dependency injection, access checkers
and sync worker.

Each module applies `dev.viaduct.pg-persistence` and declares `databaseSchema` in its
`src/main/viaduct/pg-persistence.yaml`. Original type definitions determine ownership;
references to shared types do not move those types into the referencing tenant's schema.
Existing provider API views are explicitly excluded from inferred persistence. Their
normalized backing records are bound to pg-persistence entity names and serializers by
the owning module's `StorageModule`. SQL definitions evolve through Flyway. No runtime
table-to-schema manifest is needed.

The application uses the published pg-persistence lookup, selective Node and Viaduct
connection APIs. List lookups read every provider page; connections accept Viaduct offset
cursors and return `edges`, `pageInfo`, and the compatibility `nodes` field. Nested group
connections resolve separately for each parent and alias, so each keeps its own arguments
and selections. Node hydration still batches matching selections through the runtime.
The plugin generates production placement and HBM metadata. An isolated test generator
exercises the same mapping format with custom naming strategies; it does not generate
production mappings. Hibernate metadata generation runs at build time.

## Frontend GraphQL scopes

External Groups keeps core group pagination on `/graphql` and sends provider reads,
discovery and mutations to `/graphql/github`, `/graphql/discord` or `/graphql/google`.
Each provider's EDITOR permission controls its own management actions. Provider queries
have independent loading and error state, so one failure does not discard other cards.

Dashboard group cards request membership IDs without selecting person records. External
Groups only includes person details after checking default-tenant EDITOR permission,
which matches existing person RLS. Viewers can still load group choices and provider
cards; View Users explains when roster details require additional permission.

Every login identity and impersonation transition gets a fresh query cache and page tree.
Pending requests from an old identity cannot fill the new cache. Stored impersonation
tokens are bound to the originating administrator and removed on sign-out/account change;
requests use the new token before the new queries mount. Normal token refresh retains the
current identity's cache.

Page queries remain fresh in memory for the lifetime of that identity, so navigation,
window focus and reconnects reuse loaded results. Successful GraphQL mutations centrally
invalidate the identity's query cache, including related pages that are not mounted;
active queries refresh immediately and inactive queries refresh when next used. Existing
targeted invalidations and explicit sync-job/status polling continue to work. A mutation
response arriving after an identity transition cannot invalidate the replacement cache.
The cache is local to the current browser tab: mutations in another session do not send
invalidation events, so reload the page to obtain those changes. Nothing is persisted to
browser storage, and server authorization still runs for every network request.

After the signed-in shell loads, navigation prefetches the first pages of Dashboard,
People, Groups and External Groups in the background using their existing cache keys
and caller credentials. Roster prefetch requires the core editor permission; onboarding
administration requires an administrator. Prefetch never walks every page or delays
the current screen. Clearing the identity cache stops later prefetch stages.
The shared sync summary polls only while work is pending, retrying, failed or unavailable;
healthy and empty summaries stay cached until invalidated. A local mutation refreshes
the summary and resumes polling if new sync work appears. Provider discovery queries
retain their existing refresh policies because the external services can change independently.

## Database access

All application data operations use pg-persistence. Each tenant declares its stored
record types and atomic domain operations through `StorageModule`, discovered by Java
ServiceLoader. Shared services and workers use these records through `ModulePersistence`;
the transport does not know SQL table names or select a database schema. Generated Node
lookups and public connections continue to use `DbClient`. Internal record lists use the
library's context-free `select` API, which reads every page. Public connection pagination
continues to use Viaduct's connection context.

Both paths preserve the caller's JWT and API key. Opaque service keys authenticate through
`apikey` alone; only explicitly privileged background/admin clients use them. RLS remains
the row-authorization boundary. There are no application REST table requests or profile
headers. Supabase Auth and external provider HTTP calls are separate from persistence.
Historical REST fixture setup lives only in tests.

The coordinated `20261017000000` Flyway migration gives provider backing records stable
GraphQL names and exposes module-owned domain operations in `core` and `google`. These
functions use invoker rights and restricted search paths. They retain RLS and existing
auth helper checks. Sync-job claiming is granted only to `service_role` and uses a single
`FOR UPDATE SKIP LOCKED` update. Enqueueing deduplicates active jobs under a transaction
lock. Upserts and person merges execute atomically; an error rolls all their writes back.
Policy summaries read shared access records and external groups from core through the
same persistence transport.

Generated GraphQL reads use `/rest/v1/rpc/gateloom_graphql`. This invoker-rights function
sets the complete trusted schema search path before calling `graphql.resolve`, allowing
cross-schema relationships without elevating the caller. The migration grants the required
schema/extension usage and exposes the application schemas to PostgREST. Anonymous callers
cannot execute this database RPC. Gateloom's public sign-in/configuration API still works.

## Existing databases and release procedure

`V20261014000000__split_tenant_database_schemas.sql` moves the 25 existing application table
objects with `ALTER TABLE ... SET SCHEMA`. Rows are not copied. Table identities, foreign
keys, constraints, indexes, RLS, grants, triggers and comments stay attached to the tables.
Flyway history stays in public. Auth, storage and extension-owned objects stay in place.
The migration rewrites only 13 explicitly listed application function signatures that
reference moved tables and sets their restricted search paths. It rejects missing or
extension-owned functions, preserves owners/security modes/grants, and leaves unrelated
functions and overloads untouched. API roles cannot create objects in the trusted paths.
The table move rejects missing sources and existing destination objects.
A ten-second lock timeout aborts the transaction rather than waiting indefinitely.

This release requires a maintenance window: stop old application writers and background
workers, apply the migration, then start the modular application. The old application cannot
keep serving after the table move. Rolling back application code alone is insufficient;
restore the database or apply a reviewed reverse migration as part of a coordinated rollback.

Docker builds do not connect to the database. Render's release command calls the embedded
Flyway runner through `backend/scripts/run-release-migrations.sh`, requiring `DATABASE_URL`.
Do not trigger the schema-split deployment until the maintenance window is in place.

The persistence plugin and runtime use the standard `0.1.0-SNAPSHOT` version, published
from the end of the pg-persistence PR stack, including independent database schemas.
For optional local library development, publish runtime, JDBC and plugin artifacts with
`-PreleaseVersion=0.1.0-SNAPSHOT` and
`-PisolatedRepository=/absolute/path/to/gateloom/.local/viaduct-tenant-persistence-repository`.
Production builds disable local repositories with `REMOTE_REPOSITORIES_ONLY=true`.

## Regression checks

The regular backend tests include real Viaduct Google module execution, module ownership
and GraphQL transport checks, caller header/error handling, complete record pagination,
selective Node batching, public connection pagination and independent nested aliases.
`hibernateSchemaModelTest` checks generated HBM metadata and consumer customizations.

CI runs both production upgrade and tenant-schema regression tasks. The latter checks
that unrelated functions remain byte-for-byte unchanged and that function owners,
SECURITY DEFINER/INVOKER modes and EXECUTE grants survive the move.

`tenantSchemaIntegrationTest` requires a dedicated local PostgreSQL cluster on port 55326;
it must not run against the normal development database because it changes PostgREST's
cluster-wide authenticator role configuration. It creates and drops its own database,
seeds the previous production schema, runs all intervening migrations and verifies table
identities, rows, constraints, RLS, grants, function behavior, mixed-schema rollback and
restricted-user GraphQL reads. With `TENANT_SCHEMA_HTTP_URL=http://127.0.0.1:55325` and a
PostgREST fixture, it also checks the actual HTTP GraphQL/REST paths and unauthorized reads.

`e2eTest --tests '*ModulePersistenceE2ETest'` with `E2E_PERSISTENCE=true` exercises
all provider backing records, CRUD, denied reads/writes, upserts, transactional merge
rollback, job deduplication, concurrent claims and retry scheduling against a disposable
local Supabase fixture. Run it alongside `GoogleGroupsSimulationE2ETest` for the full
browser/Pulumi workflow. The persistence migration must be applied to the fixture first. Export the fixture's
`SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`,
`SUPABASE_SERVICE_ROLE_JWT` and `E2E_DATABASE_URL` (JDBC) before running the test.
Start with an empty GitHub job queue and run before the background worker starts;
CI runs this check immediately after applying migrations. It cleans up its own users,
people, groups, provider records and jobs on success or failure.

## Module persistence production release — 2026-10-19

Backend commit `39853f7e75f9df46393afb4da108d5f9c9f774ed` deployed as
`dep-dbb1sa0m7kps73anubp0`. The backend and embedded worker were stopped, with
Render confirming no running instances, before the release. Render's pre-deploy
Flyway runner applied `20261017000000` successfully before starting the application.
Maintenance mode was disabled after Render confirmed the target commit was live.
The frontend remains on its compatible existing release.

Production verification confirmed all 25 application tables retain RLS. All 15 new
module operations use SECURITY INVOKER and deny anonymous execution; job claiming
permits `service_role` and denies `authenticated`. Health, frontend delivery, public
auth configuration and rejection of unauthenticated core/Google data requests passed.
The signed-in app shell, People, Groups and dashboard queries returned without errors.
A real Chromium session loaded Dashboard, People, Groups and External Groups with
existing records and no GraphQL or browser errors. Production checks used read
operations; mutation, concurrency and Google simulation regressions passed locally
and in GitHub CI for the deployed commit.
The temporary diagnostic auth session was revoked after verification.

A verified private application/auth backup is retained at
`.local/release-backups/before-tenant-split-20261019T133017Z.dump`; never commit it.
Automatic deployment remains disabled on `codex/tenant-schema-production`.

## Production release — 2026-10-16

Backend and frontend deployed commit `4ce0b17078cd71c90a99f1054e1a6029e28dc564`.
The backend was suspended and Render confirmed no service instances remained, stopping
both request handling and the embedded sync worker. With maintenance mode enabled,
a final application/auth database backup was taken before resuming on the release branch.
Render's pre-deploy Flyway runner applied `20261012000000`, `20261013000000` and
`20261014000000` successfully. No Flyway history repair was needed.

Production checks confirmed 25 application tables in `core` (13), `github` (4),
`asana` (2), `discord` (4) and `google` (2), all with RLS enabled. Neither `anon` nor
`authenticated` can create objects in the application schemas, `public` or `auth`.
The GraphQL wrapper uses SECURITY INVOKER and denies anonymous execution; the auth-only
user search retains its restricted search path. Backend health, public configuration,
frontend delivery and rejection of unauthenticated provider queries passed after
maintenance mode was disabled. GitHub CI, including upgrade and browser checks, passed.

Backend deployment: `dep-db94qtl9fdbs738vi1n0`; frontend deployment:
`dep-db94r2g473hc73b1faug`. The final private backup is retained locally at
`.local/release-backups/before-tenant-split-20261016T161331Z.dump` and must not be committed.
Both services use branch `codex/tenant-schema-production`; automatic deployment remains
disabled until `main` contains this release. Do not redeploy the previous application
against the moved tables. An application-only rollback cannot reverse this migration.

### GraphQL performance correction

The initial release's health checks did not detect failures in signed-in production
pages. Dashboard, People and Groups reads could exceed the database's eight-second
statement timeout; the HTTP persistence executor then reported the PostgREST error
as a GraphQL response containing neither data nor errors.

`V20261016000000__exclude_system_catalog_from_graphql_reflection.sql` removes explicit
`pg_catalog` from the wrapper's search path. pg_graphql reflects every explicitly
listed schema; the old path included roughly 3,400 functions and 171 relations in
production. Read-only profiling reduced schema introspection from about 808 ms to
103 ms by omitting the explicit system catalog. PostgreSQL still implicitly searches
`pg_catalog` before the application schemas. `pg_temp` remains explicit and last,
and SECURITY INVOKER, RLS and existing execution grants are preserved. The upgrade
regression verifies both implicit catalog precedence and exclusion from reflection.

Backend hotfix commit `c3f71890dbb148cd931c86ca21475dba7e303404` deployed as
`dep-db962ifbtjjs7399skj0`. Render applied migration `20261016000000` successfully.
The wrapper remains SECURITY INVOKER and anonymous execution remains denied; all
25 application tables still have RLS enabled. This function-setting change is
compatible with the running modular application and did not require another table-move
maintenance window. The frontend remains on `4ce0b17`.

The exact signed-in production queries were repeated: app shell 1.02 s, People 0.69 s,
Groups 1.22 s and dashboard groups 0.60 s, all without GraphQL errors. Before the fix,
Groups took 32.5 s and dashboard groups 25.25 s with errors. A real Chromium session
then loaded the dashboard, People, Groups and External Groups, verified rendered records,
and found no GraphQL or browser errors. Only read operations were exercised; the
temporary diagnostic session was revoked afterward. Both isolated production-upgrade
checks and the tenant-schema regression passed using pg_graphql `1.5.11`, matching
production. Hotfix CI subsequently failed during schema-generation scratch-database
teardown. Cleanup now uses `DROP DATABASE ... WITH (FORCE)` instead of separately
terminating connections and dropping the database, avoiding the reconnect race.
The schema-generation suite passed locally after this test-only correction.
