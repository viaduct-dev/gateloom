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
