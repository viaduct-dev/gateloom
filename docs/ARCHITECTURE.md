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

### Page GraphQL requests

Dashboard, Groups, People, Import, and Provisioning use `src/lib/page-query.ts` to
compose reads started in the same event-loop turn into one operation with root
fragments. Each React Query hook retains its cache, permission gate, and pagination.
Variables and fragment names are scoped to each read. Authentication remains separate.

For an uncached admin visit, successful page-data requests are:

| Page/action | Requests |
|-------------|----------|
| Dashboard | 1 |
| Groups | 1, then 1 more when Manage opens |
| People | 1 |
| Import | 1 |
| Provisioning | 2: permission check, then team data |
| External Groups | 2: registered groups, then provider discovery |

These counts exclude application startup, mutations, and subsequent pagination.
A GraphQL error triggers independent reads so a failed non-null root field cannot
hide healthy sections. Transport failures do not trigger that fallback.

Run `npx vitest run` for request-count, pagination, permission, and fallback tests.
With local Supabase running and frontend dependencies installed, run
`./gradlew productionSchemaUpgradeIntegrationTest --tests com.example.MigratedPageIntegrationTest`
from `backend/` to also run the real Dashboard and Groups components against a live
Viaduct HTTP endpoint and disposable migrated PostgreSQL database. This test supplies
a fixed login identity and bridges database requests to real `pg_graphql` over JDBC.
It does not modify the shared local database. Its frontend tests are skipped during
the ordinary Vitest run because the Gradle test owns their server.

`./gradlew externalGroupDiscoveryE2eTest` covers External Groups, People, Import,
and Provisioning in Chromium using the production HTTP handler and real Supabase
auth/database. Start the frontend on port 5174 with
`VITE_GRAPHQL_ENDPOINT=http://localhost:10002/graphql`; the test owns the backend
on port 10002. GitHub and Discord upstream APIs use HTTP fixtures. Configure the
local Supabase keys as for other E2E tests.
CI runs this suite with its own frontend on port 5174, alongside the ordinary
browser tests on port 5173, and includes both suites' reports in failure artifacts.

### Backend — Viaduct GraphQL (Kotlin/Ktor)

- **Local**: http://localhost:10000/graphql (also serves GraphiQL at `/graphiql`)
- **Production**: Docker container on Render with CRaC sub-second restore
- **Source**: `backend/src/main/kotlin/com/example/` (resolvers, services, plugins)
- **Schema**: `backend/src/main/viaduct/schema/*.graphqls`
- **Entry point**: `CracMain.kt` (CRaC path) or standard `embeddedServer` (non-CRaC path)
- **DI**: Koin standalone container (not a Ktor plugin — survives checkpoint/restore)

### Persistence dependencies

`backend/gradle.properties` pins the published pg-persistence runtime and plugin
snapshots. Gradle and Docker resolve persistence from Maven Central's snapshot
repository. Viaduct remains pinned in `backend/vendor/repository` to preserve the
VIADUCT-737 resolver hang fix; Docker verifies the recorded checksums. Gradle aligns
the plugin's transitive Viaduct dependencies with this same engine.

Root and nested connections call `DbClient.fetchConnection` with their generated
Viaduct contexts. Viaduct validates paging arguments and supplies offset cursors
and PageInfo. Plain list queries use `PgGraphqlClient.selectRecords`, which loads
all accessible records and keeps database continuation cursors internal.
Selective node resolvers pass their contexts to the runtime; batch node resolvers
use `fetchByInternalIdsResult` to preserve independent successes and failures.
Persistence policies live in `backend/src/main/viaduct/pg-persistence.yaml`.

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

- **Locally**: `mise run supabase-start` starts Supabase and runs the backend's `migrateLocal` Flyway task
- **Production**: The Docker builder runs Flyway using the `DATABASE_URL` build environment variable. Migration failure stops the image build, and the credential is not copied into the runtime image.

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
