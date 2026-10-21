# Gateloom

A three-tier application for federated group membership management with a React/Vite frontend, Viaduct GraphQL backend, and Supabase PostgreSQL database.

## Deploy

[![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://dashboard.render.com/blueprints/new)

See the **[Setup Guide](docs/SETUP_GUIDE.md)** for step-by-step deployment instructions with screenshots, including how to get your Supabase credentials and configure Render.

---

## Architecture

```
React Frontend (Vite)
    │
    │ GraphQL
    ▼
Viaduct Backend (Kotlin/Ktor)
    │
    │ Supabase Client
    ▼
Supabase (PostgreSQL + Auth)
```

- **Frontend**: React + Vite with shadcn/ui components
- **Backend**: Viaduct GraphQL middleware (Kotlin/Ktor)
- **Database**: Supabase PostgreSQL with Row Level Security

### Tenant modules and storage

The backend assembles six Viaduct tenant modules into one application. Each module
declares its own PostgreSQL schema in the shared database:

| Module | Database schema | Owns |
| --- | --- | --- |
| `backend/tenants/core` | `core` | People, groups, identities, governance, requests, sync jobs and audit history; auth/admin APIs |
| `backend/tenants/github` | `github` | GitHub organization/team resolvers, clients, tables and Pulumi programs |
| `backend/tenants/asana` | `asana` | Asana project resolvers, client and tables |
| `backend/tenants/discord` | `discord` | Discord server/role resolvers, client, sync executor and tables |
| `backend/tenants/google` | `google` | Google Workspace/Groups resolvers, clients, tables, Pulumi integration and simulation |
| `backend/tenants/buffer` | `buffer` | Buffer resolvers and client; no local provider tables today |

Tenant modules share services and transport through the ordinary `backend/support`
library. Application bootstrap, dependency injection, access checkers and the sync
worker remain in the backend application. These are provider/domain modules sharing
one process and database; grants and RLS enforce access across their schemas.

Each module's `src/main/viaduct/pg-persistence.yaml` selects its database schema for
generated persistence metadata. Module-owned `StorageModule` definitions bind the
persisted record types and serializers used by shared services and workers. Flyway
owns the deployed tables, constraints, grants and RLS; provider API facade types remain
excluded from inferred persistence and use their normalized backing records.

All application reads and writes use pg-persistence through the invoker-rights
`/rest/v1/rpc/gateloom_graphql` transport, preserving caller JWTs, database roles and RLS.
There are no runtime REST table adapters, profile headers, or table-to-schema manifest.
Supabase Auth and external provider APIs continue to use HTTP. The External Groups UI
sends provider operations to their scoped endpoints and checks provider management
permissions. Dashboard cards request membership IDs; full rosters retain the existing
default-tenant EDITOR requirement.

[The persistence migration](schema/migrations/core/V20261017000000__module_persistence_records.sql)
adds module-owned atomic operations for queue claiming, deduplicated enqueueing,
upserts, person merging and Google Group registration/mapping. Workers claim jobs with
`FOR UPDATE SKIP LOCKED`; simulation workers restrict claims to Google Group jobs.

See [Tenant Modules](docs/TENANT_MODULES.md) for implementation and fixture details,
and the [current Slate topology document](https://slate.airbnb.tools/33eTwJScRo)
for the current design and outstanding work.

### Existing database upgrade

Flyway applies release migrations; Liquibase supports persistence schema comparison
and generation. The schema-split migration moves all 25 existing application tables
with `ALTER TABLE ... SET SCHEMA`, preserving rows, foreign keys, indexes, RLS,
grants and triggers. Migration history stays in `public`; Supabase auth, storage
and extension-owned objects remain in place.

Docker builds do not migrate the database. Render's pre-deploy command runs the
embedded Flyway runner using `DATABASE_URL`. The runner currently reads only
`migrations/core`; provider migration directories are not discovered automatically.

**This upgrade requires a maintenance window:** stop old application writers and
workers, apply the migration, then start the modular application. Render's pre-deploy
command does not enforce that sequence. Rolling back application code alone cannot
undo the table moves.

The schema split was deployed to production on October 16, 2026, at commit `4ce0b17`,
after stopping the backend and worker and taking a database backup. All three pending
Flyway migrations succeeded; all 25 moved tables retain RLS. Backend hotfix `c3f7189`
subsequently excluded system catalogs from GraphQL reflection to eliminate signed-in
query timeouts; production browser checks passed for all four main pages. Both services
currently deploy from `codex/tenant-schema-production`, with automatic deployments disabled
until `main` includes this release. See the [release record](docs/TENANT_MODULES.md#production-release--2026-10-16).

The backend uses Viaduct `3.0.0-rc.2` and the compatible
`0.1.0-viaduct3-SNAPSHOT` persistence line, built on the end of the schema PR stack.
`backend/gradle.properties` pins one published build for the persistence plugin,
runtime, and schema tooling. See [dependency compatibility](docs/ARCHITECTURE.md#viaduct-and-persistence-versions).
Gateloom uses its typed lookups, selective Node batching and Viaduct connection API.
Connection cursors are Viaduct offset cursors; nested aliases retain independent
pagination and selections. Persistence lookups read all matching provider pages.

The migration rewrites only an explicit list of application function signatures,
preserving their owners, execution privileges and security modes. Upgrade regressions
run in CI. Identity changes discard cached queries and page state before mounting the
next session. Ownership declarations and drift checks still need consolidation.

## Local Development

```bash
# Install tools (requires mise: https://mise.jdx.dev)
mise install

# Start everything
mise run dev
```

On Windows, run these commands inside WSL 2 as your normal Linux user (never with `sudo`). If local dependencies fail to start, run `mise run diagnose-podman` to report Podman, socket, Supabase container, and failed-container log details.

Services:
- Frontend: http://localhost:5173
- GraphQL API: http://localhost:10000/graphql
- GraphiQL: http://localhost:10000/graphiql
- Supabase Studio: http://127.0.0.1:54323

### Local browser access from WSL

Normally, open the frontend at http://localhost:5173. If Windows cannot forward
localhost to WSL, get the current WSL address with `hostname -I`, then add these
values to `~/.config/gateloom/env`:

```dotenv
LOCAL_FRONTEND_URL=http://<wsl-ip>:5173
ALLOWED_ORIGINS=http://localhost:5173,http://127.0.0.1:5173,http://<wsl-ip>:5173
```

Restart with `mise run restart`, then open the `LOCAL_FRONTEND_URL`. The
frontend uses the browser hostname for the local GraphQL endpoint, so it works
through either localhost or the WSL address.

### Local OAuth with ngrok

Email and password authentication works locally without ngrok. GitHub and
Discord OAuth require a public callback URL. Store developer-specific settings
outside the repository:

```bash
mkdir -p ~/.config/gateloom
chmod 700 ~/.config/gateloom
touch ~/.config/gateloom/env
chmod 600 ~/.config/gateloom/env
```

Add the providers you use to `~/.config/gateloom/env`:

```dotenv
NGROK_AUTHTOKEN=
NGROK_DOMAIN=
GITHUB_OAUTH_CLIENT_ID=
GITHUB_OAUTH_SECRET=
DISCORD_CLIENT_ID=
DISCORD_CLIENT_SECRET=
```

Values already exported in the shell take precedence over this file. Set
`GATELOOM_ENV_FILE` to use a different external file.

Claim a static domain in the ngrok dashboard. In each OAuth provider, register
this exact callback URL:

```text
https://<ngrok-domain>/auth/v1/callback
```

Install and configure ngrok once:

```bash
mise run tunnel-setup
```

Start the tunnel and leave it running:

```bash
mise run tunnel
```

In another terminal, restart Gateloom so Supabase Auth picks up the provider
configuration:

```bash
mise run restart
```

## Documentation

Local verification of the module split covered backend regressions, packaging,
historical database upgrades, table/data/permission preservation, restricted-user
GraphQL reads and actual PostgREST Google Group registration and membership creation
across schemas. The dedicated `productionSchemaUpgradeIntegrationTest` and
`tenantSchemaIntegrationTest` tasks are not currently invoked by CI. Two opt-in
Google browser/Pulumi tests were skipped in the final regular backend run.

See [AGENTS.md](./AGENTS.md) and the docs in [docs/](./docs/) for:

- Development commands
- Architecture details
- GraphQL API reference
- Troubleshooting guide

## Costs

- **Supabase**: Free tier (500MB database, 50K auth users)
- **Render Frontend**: Free (static site)
- **Render Backend**: The checked-in blueprint uses a paid Pro instance and a persistent disk for CRaC checkpoints; see [render.yaml](render.yaml) for the configured plan.
