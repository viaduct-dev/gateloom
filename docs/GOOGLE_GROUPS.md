# Google Groups membership sync

The `google` tenant maps Gateloom groups to existing Google Groups. The Google
organization owns the groups and all policies granting access to Docs, Shared
Drives, folders, and other resources. Gateloom synchronizes ordinary `MEMBER`
memberships through its embedded Pulumi Automation API integration.

## Local simulation (recommended for development)

No Google account, domain, service account, or credentials are needed. Install
Pulumi once with `mise install pulumi`, then start the development environment:

```bash
GOOGLE_GROUP_SIMULATION=true mise run dev
```

If the environment is already running, restart its backend with the same flag.
The normal startup applies local migrations. Sign in with `EDITOR` access to the
Google tenant, open **External Groups → Google Groups**, click **Use sample
group**, then **Register Google Group**.

The simulated organization has domain `gateloom.test`, group
`docs@gateloom.test`, owner `owner@gateloom.test`, and an unmanaged member
`unmanaged@gateloom.test`. Add a Google external identity such as
`alice@gateloom.test` to your Gateloom user, then map their internal group to the
sample group. Every member of that internal group needs a valid Google identity.
Mapping changes queue the same sync jobs as live mode. Preview/apply results show
the simulated additions, removals, current managed members, and preserved members.
Remove the mapping and confirm the managed member is removed while the owner and
unmanaged member remain.

In simulation mode the background worker processes only Google Group jobs,
leaving other integrations' queues untouched.

The simulation uses real Pulumi Automation API previews/applies with local
component resources, without loading the Google provider. Membership state
persists locally under `~/.pulumi` across backend restarts in project
`gateloom-google-simulation`, separate from live project `gateloom-google`.
For an isolated regression, set `GOOGLE_GROUP_SIMULATION_BACKEND_URL` to a
`file://` URL pointing at a temporary directory.
Simulation targets are rejected in live mode,
and live targets are rejected in simulation mode. Turn the flag off and restart
the backend to return to live mode; use separate group registrations for each.

Simulation validates Gateloom's workflow and membership rules. Real Google API
permissions, provider behavior, and document access still need a live smoke test.

To run the real Pulumi simulation smoke test against temporary local state:

```bash
cd backend
GATELOOM_TEST_PULUMI_SIMULATION=true mise exec -- ./gradlew test --tests '*GoogleGroupSimulation*' -x startSupabase -Pksp.incremental=false
```

The real Chromium regression is opt-in. With local Supabase and the backend/frontend
running in simulation mode, export the local `SUPABASE_SERVICE_ROLE_KEY` and
`SUPABASE_SERVICE_ROLE_JWT` (the latter is the legacy JWT from `supabase status`).
Run from `backend`:

```bash
E2E_GOOGLE_SIMULATION=true E2E_PULUMI_BACKEND_URL=file://~ mise exec -- ./gradlew e2eTest --tests '*GoogleGroupsSimulationE2ETest' -x startSupabase -Pksp.incremental=false
```

`E2E_PULUMI_BACKEND_URL` must match the backend's simulation state URL. Optional
`E2E_APP_URL` and `E2E_API_URL` select the frontend and base GraphQL endpoint
(defaults: `http://localhost:5173` and `http://localhost:10000/graphql`). Use
browser-compatible ports; Chromium blocks port `10080`. The test uses local
PostgreSQL on `54322` and requires that the sample target is not already registered.
`E2E_DATABASE_URL` can select a disposable local database instead. Point the test's
Supabase URL and both running servers at that same database, and configure the
frontend's Supabase settings and backend's `ALLOWED_ORIGINS` for their test ports.
It creates temporary non-admin editor/viewer accounts and groups and removes them
afterward. It checks actual Pulumi state, automatic reconciliation, preview,
overlapping mappings, viewer restrictions, missing-identity failure/retry, final
removal, and preservation of unrelated provider queues.

## Test organization

[Cloud Identity Free](https://cloud.google.com/identity/docs/editions) provides an
ongoing environment for testing organization-managed groups without a paid
Workspace subscription. You need a domain you control and DNS access to verify
it. Complete signup and verification in Google, then create a dedicated group and
test users. Full Docs/Shared Drive access testing requires a suitable Workspace
subscription or trial; membership synchronization itself does not.

Give the test group an organization-controlled owner and at least one manually
added member, to verify that Gateloom preserves memberships it does not own.
Google Group settings determine whether external users can be added; Gateloom
does not change those settings.

## Credentials and local setup

1. Enable the Admin SDK API in a Google Cloud project and create a service account
   with domain-wide delegation enabled.
2. A domain administrator must authorize that service account's OAuth client ID
   in the Google Admin console for these scopes:
   - `https://www.googleapis.com/auth/admin.directory.group.readonly`
   - `https://www.googleapis.com/auth/admin.directory.group.member`
3. Find the Workspace/Cloud Identity customer ID, such as `C01234567`, and the
   delegated administrator email. The administrator needs permission to read
   groups and manage their memberships.
4. Store credentials in the local environment or deployment secret store. Never
   commit the service account key. For `example.com`, configure:

   ```text
   GOOGLE_DOMAINS=example.com
   GOOGLE_SERVICE_ACCOUNT_JSON_EXAMPLE_COM=<full service account JSON>
   GOOGLE_ADMIN_EMAIL_EXAMPLE_COM=admin@example.com
   GOOGLE_CUSTOMER_ID_EXAMPLE_COM=C01234567
   ```

   Variable suffixes use uppercase domain names with dots/hyphens replaced by
   underscores. Multiple domains can be listed in `GOOGLE_DOMAINS`, each with its
   own credentials and customer ID.
5. Run `mise install pulumi` to install the pinned CLI (`3.200.0`), which supports
   parameterized providers.
   Gateloom pins the Terraform provider bridge to `0.8.0` and the Google Workspace
   provider schema to `0.7.0`. The provider is dynamically bridged from
   `registry.opentofu.org/hashicorp/googleworkspace`; no separately published Java
   SDK is needed. Initial provider use downloads the bridge and provider.
6. Start dependencies and apply local migrations with `mise run deps-start`, then
   restart the backend and frontend. The backend needs its Supabase service-role
   key to run queued sync jobs.

State uses the existing `PULUMI_BACKEND_URL` and `PULUMI_CONFIG_PASSPHRASE`
configuration. Preserve that state: it records membership ownership. Use durable
state storage for deployment. Credentials are secret Pulumi inputs; configure a
secrets provider/passphrase appropriate for shared deployments.

## Using Gateloom

In **External Groups → Google Groups**, enter the configured domain and the email
of an existing Google Group, then register it. Gateloom resolves its stable ID
through Pulumi; it does not create a group in Google.

Give each person a Google external identity containing their Google account email.
Map an internal Gateloom group to the registered Google Group. Mapping changes and
internal membership changes automatically queue reconciliation. Use **Preview**
to inspect proposed changes or **Sync membership** to apply them. The most recent
automatic or manually requested job displays status, plan summary, and errors.

Editing mappings requires `EDITOR` permission on the `google` tenant. Viewing the
new Google Group types requires tenant access. The organization separately
controls what the Google memberships grant.

The migration registers the `google` tenant governance record if needed. Have an
administrator grant your Gateloom group `EDITOR` access to that tenant.

## Membership ownership

- Desired membership is the union of Google identities in all mapped active
  Gateloom groups. Missing/invalid identities block the whole sync.
- Pre-existing members, owners, managers, and nested groups are preserved and
  never automatically imported into Pulumi.
- Gateloom creates ordinary user memberships and removes only its own
  `GroupMember` resources in the target's stack.
- Removing one mapping keeps members covered by another mapping. Archiving an
  internal group removes its contribution to the union.
- An externally promoted or renamed managed member blocks sync before membership
  changes. To transfer ownership to the organization, an administrator can remove
  that membership's resource from Pulumi state using `pulumi state delete
  <resource-URN>` in the target stack. This leaves the membership in Google; the
  next sync preserves it as organization-managed. Check the target/resource first.
- Clearing a Google Group target removes only managed memberships. It never
  suspends/deletes Workspace accounts or changes sharing policies.

Each target uses project `gateloom-google`, stack `group-<asset-UUID>`.
Registration uses a lookup stack containing a provider and read-only data source
calls. Existing Workspace-domain registrations remain separate resources.

## Validation

Tests require no Google credentials:

```bash
cd backend
./gradlew test --tests '*GoogleGroupSyncTest' --tests '*GoogleWorkspacePulumiTest' --tests '*GoogleTenantIntegrationTest' -x startSupabase -Pksp.incremental=false
```

Reconciliation tests cover overlapping mappings, identity failures, ownership,
role preservation, email renames, and retry state. Pulumi mocks exercise the real
SDK serializer and lookup decoder.

To validate migration constraints, atomic mapping changes, sync-job creation,
and non-admin editor permissions against local Supabase, run the following from
the repository root. All schema changes and fixtures roll back:

```bash
psql 'postgresql://postgres:postgres@127.0.0.1:54322/postgres' -X -f backend/src/test/resources/google-group-migration-smoke.sql
```

For a live smoke test, use the dedicated Cloud Identity group through Gateloom:

1. Register the group and map an internal group with one test identity that is not
   already a Google Group member. Confirm automatic sync adds the member.
2. Preview and sync again; confirm there are no membership changes.
3. Map a second internal group containing the same person. Remove the first
   mapping; confirm the person remains a member.
4. Remove the last mapping; confirm only the managed member is removed, while
   manually added members and owner/manager roles remain unchanged.
5. Add a missing/invalid Google identity to a mapped group; confirm the job fails
   visibly and does not revoke existing memberships.

Inspect results in Google's Admin console. Exercise reconciliation through
Gateloom, rather than direct Google API writes.
