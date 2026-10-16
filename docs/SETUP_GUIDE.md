# Setup Guide

For Google Groups membership sync and a Cloud Identity Free test organization,
see [Google Groups setup](GOOGLE_GROUPS.md).

This guide walks you through deploying the Viaduct Batteries Included template to [Render.com](https://render.com) using a Render Blueprint, with [Supabase](https://supabase.com) as the database backend.

## Prerequisites

- A [GitHub](https://github.com) account
- A [Supabase](https://supabase.com) account (free tier works)
- A [Render](https://render.com) account (free tier works)

---

## Part 1: Get Your Supabase Credentials

Before deploying to Render, you need three values from your Supabase project:

| Value | Where to find it |
|-------|-----------------|
| `SUPABASE_PROJECT_ID` | Settings > General > **Project ID** |
| `SUPABASE_ANON_KEY` | Settings > API Keys > **Legacy anon, service_role API keys** tab |
| `SUPABASE_SERVICE_ROLE_KEY` | Settings > API Keys > **Legacy anon, service_role API keys** tab |

### Step 1: Create or select a Supabase project

1. Go to [supabase.com/dashboard](https://supabase.com/dashboard) and sign in.
2. Select your organization, then select your project (or create a new one).

![Supabase projects page](setup-guide/02-supabase-projects.png)

### Step 2: Copy your Project ID

1. In the left sidebar, click **Project Settings** (gear icon at the bottom).
2. On the **General** tab, find the **Project ID** field.
3. Click **Copy** to copy it. Save this value -- you'll need it as `SUPABASE_PROJECT_ID` when deploying.

![Supabase General Settings showing Project ID](setup-guide/03-supabase-general-settings.png)

> **Note:** Your Supabase URL is derived from this Project ID: `https://<project-id>.supabase.co`

### Step 3: Copy your API keys

1. Still in Project Settings, click **API Keys** in the left sidebar.
2. Click the **"Legacy anon, service_role API keys"** tab (not "Publishable and secret API keys").

![Supabase API Keys page showing the two tabs](setup-guide/04-supabase-api-keys.png)

3. On the Legacy tab, you'll see two keys:
   - **anon** (public) -- Copy this value. This is your `SUPABASE_ANON_KEY`.
   - **service_role** (secret) -- Click **Reveal**, then copy. This is your `SUPABASE_SERVICE_ROLE_KEY`.

![Legacy API keys showing anon and service_role keys](setup-guide/05-supabase-legacy-api-keys.png)

> **Important:** Use the keys from the **Legacy** tab, not the "Publishable and secret API keys" tab. The legacy `anon` and `service_role` JWT keys are what Supabase SDKs expect.

> **Security:** The `service_role` key bypasses Row Level Security. Never expose it in client-side code. It is only used server-side by the Viaduct backend.

### Step 4: Enable Email Auth

1. In the Supabase sidebar, go to **Authentication** > **Providers** > **Email**.
2. Make sure Email auth is **enabled** (it is by default on new projects).

---

## Part 2: Deploy to Render.com

### Step 1: Open the Blueprint deploy page

Open Render's Blueprint deploy page and select the repository containing this `render.yaml`:

**[Deploy to Render](https://dashboard.render.com/blueprints/new)**

If you're not signed in, you'll see the Render login page. Sign in with GitHub, GitLab, Google, or email.

![Render sign-in page](setup-guide/07-render-login.png)

### Step 2: Configure the Blueprint

After signing in, you'll see the Blueprint configuration page:

![Render Blueprint configuration page](setup-guide/08-render-after-login.png)

1. **Blueprint Name** -- Enter a name for your deployment (e.g., `gateloom`).
2. **Branch** -- Select the branch you want Render to deploy.
3. **Blueprint Path** -- Leave as the default (`render.yaml`).

### Step 3: Enter your Supabase credentials

Render will prompt you for the environment variables defined in `render.yaml`. Enter the API credentials and database connection string from Supabase:

| Render Environment Variable | Supabase Value |
|----------------------------|----------------|
| `SUPABASE_PROJECT_ID` | The Project ID from Settings > General |
| `DATABASE_URL` | The pooler connection string from the **Connect** dialog |
| `SUPABASE_ANON_KEY` | The `anon` key from the Legacy API keys tab |
| `SUPABASE_SERVICE_ROLE_KEY` | The `service_role` key from the Legacy API keys tab |

You can verify or update these values after deployment by going to the [Render Dashboard](https://dashboard.render.com), clicking on **gateloom-backend**, then selecting **Environment** in the left sidebar. You'll see the Supabase credentials listed there:

![Render Environment Variables for gateloom-backend](setup-guide/11-render-env-vars.png)

> The other environment variables (`ALLOWED_ORIGINS` and `VITE_GRAPHQL_ENDPOINT`) are auto-configured by Render using service linking -- you don't need to set them.

### Step 4: Deploy

Click **Deploy Blueprint**. Render will create two services:

- **gateloom-backend** -- A Docker web service running the Viaduct/Kotlin GraphQL backend
- **gateloom** -- A static site serving the React frontend

The backend build takes several minutes on the first deploy (JVM/Gradle build). Subsequent deploys are faster due to Docker layer caching.

### Step 5: Verify deployment

Once both services show **Deployed** status, your application is live.

![Render dashboard showing deployed services](setup-guide/09-render-dashboard.png)

You can also check the Blueprints page to confirm the blueprint is synced:

![Render Blueprints page showing synced status](setup-guide/10-render-blueprints.png)

> **Note:** On the free tier, the backend spins down after ~15 minutes of inactivity. The first request after idle will take 30-60 seconds (JVM cold start). Upgrade to the Starter plan ($7/mo) in `render.yaml` for always-on.

---

## Part 3: Connect Discord (optional)

Gateloom can sync Discord server membership and assign Discord roles to members based on their Gateloom group memberships. This requires a Discord bot in your server.

### Step 1: Create a Discord application and bot

1. Go to [discord.com/developers/applications](https://discord.com/developers/applications) and click **New Application**.
2. Give it a name (e.g., `ViaAccess`) and click **Create**.
3. In the left sidebar, click **Bot**.
4. Click **Reset Token**, confirm, then copy the token. This is your `DISCORD_BOT_TOKEN`.
5. Under **Privileged Gateway Intents**, enable **Server Members Intent** (required to list guild members).

### Step 2: Invite the bot to your server

Open this URL to invite the ViaAccess bot to your Discord server:

**[Invite ViaAccess to your server](https://discord.com/oauth2/authorize?client_id=1511430913739853985&permissions=268435462&integration_type=0&scope=bot)**

This link pre-selects the required permissions (Manage Roles, Create Instant Invite, Kick Members). Authorize it for the server you want Gateloom to manage.

### Step 3: Position the bot role above any roles it should manage

Discord only allows a bot to assign roles that are **below its own role** in the server hierarchy. After inviting the bot, you must drag its role above any roles you want Gateloom to manage:

1. In your Discord server, click the server name at the top of the channel list.
2. Select **Server Settings** from the dropdown.
3. Click **Roles** in the left sidebar.
4. Find the bot's role (e.g., **ViaAccess**) in the list.
5. Drag it **above** any roles you want Gateloom to be able to assign (e.g., `member`, `airbnb`).
6. Click **Save Changes**.

> **Important:** If the bot role is not above the target roles, all role assignment attempts will fail with a 403 error. This is a Discord requirement — the hierarchy must be set correctly before running any sync.

### Step 4: Add the bot token to Render

In the [Render Dashboard](https://dashboard.render.com), click **gateloom-backend** → **Environment** and add:

| Variable | Value |
|----------|-------|
| `DISCORD_BOT_TOKEN` | The token you copied in Step 1 |

Click **Save Changes**. Render will redeploy the backend automatically.

---

## Part 4: Connect GitHub (optional)

Gateloom can sync GitHub organization and team memberships — listing teams, reading members, and adding or removing members to keep teams in sync with Gateloom groups. This requires a GitHub personal access token (PAT) with org write permissions.

> **Note:** GitHub App support is planned for a future release. Apps are better suited for deployments that need to manage multiple GitHub organizations, since each org installs the App independently rather than sharing a single token. For now, a PAT is the recommended approach.

### Step 1: Create a personal access token

You can use either a **classic PAT** or a **fine-grained PAT**. A dedicated machine account (a GitHub account that exists solely for Gateloom, added as an org member) is recommended so the token isn't tied to a personal account.

**Classic PAT (simpler):**

1. Go to [github.com/settings/tokens](https://github.com/settings/tokens) and click **Generate new token (classic)**.
2. Give it a descriptive name (e.g., `gateloom`).
3. Set an expiration that matches your rotation policy.
4. Under **Select scopes**, check **`write:org`** (this includes `read:org`).
5. Click **Generate token** and copy it immediately — GitHub will not show it again.

**Fine-grained PAT (more restrictive):**

1. Go to [github.com/settings/tokens](https://github.com/settings/tokens) and click **Generate new token (Fine-grained)**.
2. Set **Resource owner** to the GitHub organization you want to manage.
3. Under **Organization permissions**, set **Members** to **Read and write**.
4. Click **Generate token** and copy it.

### Step 2: Add the token and org to Render

In the [Render Dashboard](https://dashboard.render.com), click **gateloom-backend** → **Environment** and add:

| Variable | Value |
|----------|-------|
| `GITHUB_TOKEN` | The PAT you generated in Step 1 |
| `GITHUB_ORG` | Your GitHub organization slug (e.g., `my-org`) |

If you manage **multiple organizations** with one token, use `GITHUB_ORGS` instead of `GITHUB_ORG`:

| Variable | Value |
|----------|-------|
| `GITHUB_TOKEN` | The PAT (must be authorized for all listed orgs) |
| `GITHUB_ORGS` | Comma-separated org slugs (e.g., `my-org,another-org`) |

Click **Save Changes**. Render will redeploy the backend automatically.

---

## Troubleshooting

### Backend deploy fails
- Check the deploy logs in Render for error details
- Verify your Supabase credentials are correct
- Make sure the `service_role` key is from the **Legacy** tab

### Frontend can't connect to backend
- The `VITE_GRAPHQL_ENDPOINT` is auto-configured. Check that the backend is deployed and healthy first.
- Visit your backend's `/health` endpoint -- it should return `OK`

### Database migrations
Migrations from `schema/migrations/core/` run in Render's release step through the embedded Flyway runner. They require `DATABASE_URL`; a failed migration stops the release. The schema-split migration requires a maintenance window; see [TENANT_MODULES.md](TENANT_MODULES.md).

### Checking configuration
Visit your backend's `/setup` endpoint to see the current configuration status of your deployment.

---

## Next Steps: Fork and Customize

To build your own application on top of this template, fork the repository so you can make changes and have Render auto-deploy them.

### Step 1: Fork the repository

1. Go to this repository on GitHub.
2. Click **Fork** in the top-right corner.
3. Select your GitHub account (or organization) as the owner.
4. Keep the default branch settings and click **Create fork**.

### Step 2: Point your existing services to the fork

If you already deployed the template using the Blueprint in Part 2, you can switch each service to pull from your fork instead of creating a new Blueprint:

1. Go to the [Render Dashboard](https://dashboard.render.com) and click on a service (e.g., **gateloom-backend**).
2. Click **Settings** in the left sidebar.
3. Scroll down to **Build & Deploy**. You'll see the **Repository** and **Branch** fields with **Edit** buttons.
4. Click **Edit** next to **Repository** and change it to your fork's URL.
5. Optionally change the **Branch** to whichever branch you want to deploy from.
6. Repeat for the **gateloom** service.

![Render Settings showing Repository and Branch with Edit buttons](setup-guide/12-render-settings-repo-branch.png)

Alternatively, you can create a fresh Blueprint deployment from your fork by going to [dashboard.render.com/blueprints/new](https://dashboard.render.com/blueprints/new), selecting your forked repository, and entering your Supabase credentials as described in [Part 2, Step 3](#step-3-enter-your-supabase-credentials).

### Step 3: Enable auto-deploy

By default, Render auto-deploys when you push to the connected branch. Every time you push changes to your fork, Render will automatically rebuild and deploy both the frontend and backend.

### Step 4: Start customizing

From here you can modify the template to build your own application:

- **Add database tables** -- Create new SQL migrations in `schema/migrations/`
- **Add GraphQL types and resolvers** -- Define schema in `backend/tenants/<tenant>/src/main/viaduct/schema/` and implement resolvers in `backend/tenants/<tenant>/src/main/kotlin/com/example/tenants/<tenant>/`
- **Build your UI** -- Add React components and pages in `src/`

See the project's `AGENTS.md` and `docs/IMPLEMENTING_A_RESOURCE.md` for detailed guidance on adding new resources across all three layers.
