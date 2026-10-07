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

### Persistence dependency and database checks

Administrator-only operations use `@requiresAdmin` in the GraphQL schema. Viaduct's
checker enforces it using the verified request identity, before mutations run, even
when the caller selects the admin schema. Group membership, tenant permissions, and
"admin or self" policies remain separate checks. Authorization denials are GraphQL
errors; mutation `userErrors` remain for business validation failures.

`backend/gradle.properties` pins the pg-persistence runtime and plugin artifacts
from Maven Central's snapshot repository. Gateloom retains its Viaduct engine in
`backend/vendor/repository`, including the resolver hang fix. Gradle uses the same
engine for the persistence plugin and application; Docker verifies its
`SHA256SUMS`. See [`backend/vendor/README.md`](backend/vendor/README.md) for provenance.
No developer's local Maven repository or sibling checkout is required.

Persistent node resolver implementations retain Kotlin `@Resolver`. The pg-persistence
plugin supplies their missing SDL `@resolver(isSelective: true)` declarations automatically;
`Group` also gets `isBatching: true` from its `batchResolve` implementation. Explicit SDL
metadata remains authoritative. The library derives scalar ownership and requested
relationships from each generated node context.
Connection field resolvers use `DbClient.fetchConnection` with Viaduct's modern
connection arguments and cursors. External provider types remain excluded in
`backend/src/main/viaduct/pg-persistence.yaml`.

To verify an unpublished plugin build, publish it to a local Maven directory using the
version in `pgPersistencePluginVersion` and pass
`-PpgPersistencePluginRepository=/path/to/repository` to Gradle. This optional override
uses the same runtime pin and vendored Viaduct engine as the published build.

With local Supabase running, run these checks from `backend/`:

```bash
./gradlew test -x startSupabase
./gradlew productionSchemaUpgradeIntegrationTest hibernateSchemaModelTest schemaGenerationIntegrationTest -x startSupabase
```

The migration tests create disposable databases and execute the frontend's Groups
and External Groups queries through Gateloom and real pg_graphql. The page tests
use the local Supabase administrator to provision permissions; override
`MIGRATION_UPGRADE_DATABASE_ADMIN_USER` if needed. They never use production.

### Browser tests

Start the app and local Supabase with `mise run dev`. In another terminal, from
`backend/`, install Chromium once and run the browser tests:

```bash
./gradlew installPlaywrightBrowsers
SUPABASE_PUBLIC_URL=http://127.0.0.1:54321 \
  E2E_APP_URL=http://localhost:5173 \
  E2E_API_URL=http://localhost:10000/graphql \
  ./gradlew e2eTest -x startSupabase
```

Use the same Supabase URL and credentials as the running app. The tests use real
HTTP requests, sign in through the browser, and verify Groups, External Groups,
group creation, and non-admin access after onboarding approval. They create unique
test data in local Supabase and clean it up afterward; they do not reset the database.
CI runs these checks against a fresh local Supabase instance.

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

See [AGENTS.md](./AGENTS.md) and the docs in [docs/](./docs/) for:
- Development commands
- Architecture details
- GraphQL API reference
- Troubleshooting guide

## Costs

- **Supabase**: Free tier (500MB database, 50K auth users)
- **Render Frontend**: Free (static site)
- **Render Backend**: Free (512MB RAM, spins down after inactivity)
  - Upgrade to Starter ($7/mo) for always-on
