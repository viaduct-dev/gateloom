# Architecture

## Overview

```
React Frontend (Vite)          Viaduct Backend (Kotlin/Ktor)       Supabase PostgreSQL
port 5173                      port 10000                          port 54321

  GraphQL queries/mutations       Supabase Kotlin Client              RLS policies
  Authorization: Bearer <jwt>     authenticatedClient per request     enforce group membership
  X-User-Id: <uuid>
```

The frontend sends GraphQL requests to the Viaduct backend, which creates an authenticated Supabase client per request using the user's JWT. Supabase row-level security policies enforce access control at the database level.

## Services

### Frontend — React/Vite

- **Local**: http://localhost:5173 (Vite dev server with HMR)
- **Production**: Static site on Render (free tier)
- **Source**: `src/` — components, pages, hooks, GraphQL client
- **Auth**: Stores Supabase JWT in memory, passes it to backend via headers
- **Config**: Fetches Supabase URL and anon key from backend at runtime (`supabaseConfig` query) so no credentials are hardcoded in the frontend build

### Backend — Viaduct GraphQL (Kotlin/Ktor)

- **Local**: http://localhost:10000/graphql (also serves GraphiQL at `/graphiql`)
- **Production**: Docker container on Render with CRaC sub-second restore
- **Source**: `backend/src/main/kotlin/com/example/` (resolvers, services, plugins)
- **Schema**: `backend/tenants/<tenant>/src/main/viaduct/schema/*.graphqls`
- **Entry point**: `CracMain.kt` (CRaC path) or standard `embeddedServer` (non-CRaC path)
- **DI**: Koin standalone container (not a Ktor plugin — survives checkpoint/restore)

#### Viaduct and persistence versions

Gateloom targets the published Viaduct `3.0.0-rc.2` release candidate and the
compatible persistence build `0.1.0-viaduct3-20261021.155548-1`. The exact deployment
versions are pinned in `backend/gradle.properties`; `persistenceVersion` selects
the Gradle plugin, runtime, and schema tooling together, including transitive
persistence dependencies. Production builds set `REMOTE_REPOSITORIES_ONLY=true`
and resolve from Maven Central and the Sonatype snapshot repository.

Viaduct 3 requires Kotlin `2.3.21`, KSP `2.3.7`, and both the API and runtime
fat jars. The build selects these automatically for Viaduct 3 and later. The
compatible persistence runtime obtains selection metadata through
`InternalSelectionSet` and engine selections through `EngineSelectionSetProvider`.
The older `0.1.0-SNAPSHOT` targets Viaduct 2.1 and invokes removed APIs; do not
combine it with Viaduct 3.

The persistence build was published from commit `711ff54` through the
[verified snapshot workflow](https://github.com/viaduct-dev/pg-persistence/actions/runs/39628279577).
[Persistence PR #42](https://github.com/viaduct-dev/pg-persistence/pull/42)
contains the adapter and the sample compatibility updates. The runtime, plugin,
JDBC, DBOS, and Gradle marker publications all use the same timestamped version.

RC2 validation includes the full persistence build (895 tests, six optional
skips), Gateloom's backend suite (114 tests, three optional skips), 17 schema
and migration tests, live module CRUD/RLS/queue checks, and the full Google
Groups browser simulation. Gateloom is also built and tested with implicit
local repositories disabled against the exact published snapshot.

The compatibility work builds on persistence schema-stack tip
`397494d3e39c71de625eb5cd7dc6f29592befc3a`, preserving independent tenant database
schemas. It also puts the matching Kotlin runtime ahead of Gradle 8's bundled
Kotlin 2.0 jars in plugin tests. This fixes coroutine exception recovery with
assertions enabled, without catching `Throwable` or `Error`.

For local library development, `VIADUCT_MAVEN_REPOSITORY` and
`PERSISTENCE_MAVEN_REPOSITORY` select isolated Maven repositories, including
plugin markers. These explicit overrides take precedence even with
`REMOTE_REPOSITORIES_ONLY=true`; that setting still excludes implicit local
repositories and Maven Local. After publishing persistence into an isolated
repository with `publishToMavenLocal -Dmaven.repo.local=/absolute/repository`,
run:

```bash
cd backend
PERSISTENCE_MAVEN_REPOSITORY=/absolute/repository \
REMOTE_REPOSITORIES_ONLY=true \
./gradlew -PpersistenceVersion=0.1.0-viaduct3-SNAPSHOT \
  test hibernateSchemaModelTest schemaGenerationIntegrationTest \
  tenantSchemaIntegrationTest productionSchemaUpgradeIntegrationTest \
  verifyNoBroadFailureCatches installDist
```

Schema integration tests require a disposable local database; see the relevant
Gradle task configuration before supplying `SCHEMA_TEST_DATABASE_URL`. Google
browser simulation additionally requires the isolated auth, backend, frontend,
and Pulumi simulation services. See [TENANT_MODULES.md](TENANT_MODULES.md) for
the persistence plugin repository and tenant ownership configuration.

An earlier exact-source compatibility check used Treehouse master
`ec7fad1de10fd9e36dd15ce2c5c3fc00ca3d01a7` (2026-10-19), exported as
`4.0.0-treehouse.ec7fad1-SNAPSHOT`. That local source build is separate from the
published RC2 deployment dependency.

### Database — Supabase PostgreSQL

- **Local**: Runs in Podman containers via Supabase CLI
  - API: http://127.0.0.1:54321
  - PostgreSQL: `postgresql://postgres:postgres@127.0.0.1:54322/postgres`
  - Studio: http://127.0.0.1:54323
- **Production**: Hosted Supabase project (supabase.com)
- **Migrations**: `schema/migrations/*.sql` — applied by Flyway during deployment and by the local `supabase-start` mise task
- **Auth**: Supabase Auth with email provider. JWT expiry: 3600s. Email confirmation disabled for local dev.

## Tool Management — mise

[mise](https://mise.jdx.dev/) manages all tools and orchestrates development. Running `mise install` installs:

- **Java JDK 21** — Viaduct/Kotlin backend
- **Podman** — Container runtime for local Supabase
- **Supabase CLI** — Local Supabase management

Environment variables are set automatically in `mise.toml` — no manual exports needed.

Key tasks:

| Task | What it does |
|------|-------------|
| `mise run dev` | Start everything (Podman + Supabase + backend + frontend) |
| `mise run deps-start` | Start Podman + Supabase only |
| `mise run backend` | Build and start backend (starts deps first) |
| `mise run frontend` | Start Vite dev server |
| `mise run test` | Run backend tests (starts Supabase automatically) |
| `mise run status` | Show Podman and Supabase status |
| `mise run stop` | Stop Supabase and Podman |
| `mise run diagnose-podman` | Debug Podman socket issues |

## CRaC (Docker Production Startup)

The production Docker image (`backend/Dockerfile`) uses [CRaC](https://openjdk.org/projects/crac/) with Azul Zulu Warp to snapshot the JVM heap after full initialization. At runtime, the container restores from the snapshot in ~368ms instead of doing a cold JVM start. This is transparent — no application code changes needed for normal development.

## Database Migrations

Migrations live in `schema/migrations/` and are applied in two ways:

- **Locally**: `mise run supabase-start` starts Supabase, runs the backend's `migrateLocal` Flyway task, and refreshes PostgREST's schema cache
- **Production**: Render runs the embedded Flyway runner in its release step, using `DATABASE_URL`. Docker builds do not access the database. The schema-split release requires a maintenance window; see [TENANT_MODULES.md](TENANT_MODULES.md).

To reset locally: `supabase db reset`

## Podman

Supabase CLI uses Docker-compatible containers. This project uses Podman instead of Docker. The startup task configures the correct API for each platform:

- **macOS**: initializes and starts a Podman machine, then uses its forwarded socket.
- **Linux/WSL 2**: uses native rootless Podman and starts a user-owned `podman system service` socket. If systemd is available, the task first tries `podman.socket` activation.

`DOCKER_HOST` is selected by `.mise/scripts/get-podman-socket.sh`; no manual export is normally needed. The detector honors `CONTAINER_HOST`, asks Podman for its default local connection and native Linux service path, then falls back to the platform defaults.

### Troubleshooting

**Podman or Supabase will not start:**

```bash
mise run diagnose-podman
mise run podman-start
mise run supabase-start
```

The diagnostic output includes WSL detection, systemd status, the selected socket, tool installation, all Supabase container states, and logs from containers that exited unsuccessfully.

On Windows, run all development commands inside a WSL 2 distribution as your normal Linux user, not through `sudo`, PowerShell, or Command Prompt. `podman info` must work inside that distribution. Enabling systemd in WSL is recommended but not required because the startup task can run the Podman API service directly.

**Backend won't start:**

1. `mise install` — ensure Java 21 and tools are installed
2. `supabase status` — ensure Supabase is running
3. Check `java -version` shows 21

**Database needs reset:**

```bash
supabase db reset    # Reapply all migrations from scratch
```

## Deployment — Render.com

Defined in `render.yaml`. Two services:

- **gateloom-backend** — Docker web service (CRaC restore, port 10000)
- **gateloom** — Static site (Vite build output from `./dist`)

`ALLOWED_ORIGINS` and `VITE_GRAPHQL_ENDPOINT` are auto-configured via Render service linking. Only three credentials are needed: `SUPABASE_PROJECT_ID`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`.

See [`SETUP_GUIDE.md`](SETUP_GUIDE.md) for step-by-step deployment instructions.
