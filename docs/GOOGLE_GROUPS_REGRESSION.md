# Google Groups simulation regression — 2026-10-13

The complete Google Groups simulation workflow passed through real Chromium,
the React UI, scoped Viaduct GraphQL, local Supabase authentication/RLS,
the background sync worker, and real Pulumi Automation API previews/applies.
No Google credentials or Google organization were used.

## Results

| Check | Result |
|-------|--------|
| Chromium Google Groups workflow | Passed |
| Standard backend suite | 116 passed, 1 opt-in browser test skipped (run separately above) |
| Frontend suite | 64 passed across 10 files |
| Transactional Google database regression | Passed; rolled back |
| Diff whitespace check | Passed |

The browser test verifies a non-admin Google editor can register the sample group
and register it again idempotently, map an internal group, and receive an
automatic successful membership sync. It checks actual Pulumi state contains only
the managed user, preserving the organization owner and unmanaged member even
when they belong to the mapped internal group.

An unchanged preview leaves state intact. Overlapping internal mappings retain
the user when the first mapping is removed. A non-admin viewer can view the
target, sees no management controls, and cannot register, map, unmap, or sync it.
Removing a required identity causes visible failure without membership removal;
restoring it and expediting the scheduled retry succeeds on attempt two.
Removing the last mapping deletes the managed membership and preserves the
organization members.

The regression also verifies unrelated provider job IDs/statuses remain
unchanged. Simulation workers now claim only Google Group jobs and do not enqueue
Discord recovery work. The temporary users, people, groups, mappings, Google
target, sync jobs, and target Pulumi stack were removed. Both temporary servers
were stopped. The Google schema remains installed in local Supabase.

## Additional findings

- Normal local migration startup failed on an existing Flyway checksum mismatch
  for migration `20260825000000`: applied checksum `1297926666`, local checksum
  `-1758581182`. The regression applied only the Google Groups SQL directly to
  local Supabase. Existing Flyway history was left unchanged; normal migration
  startup still needs that mismatch resolved.
- The existing `GetExternalGroupsPage` query sends GitHub, Discord, and Workspace
  fields to the default scoped endpoint for non-admin users. The backend reports
  `FieldUndefined` errors for those fields. The Google Groups panel independently
  uses `/graphql/google` and works. Provider counts and labels now use the
  default-scoped dashboard summary and include Google Groups. The legacy query
  was subsequently split by tenant; see the UI scope and roster regression below.

## Demo sidebar regression

The sidebar now uses the default-scoped `dashboardSummary` query, which includes
visible Google Group memberships, instead of the legacy provider-specific page
query. It refreshes every five seconds and distinguishes loading or failed
requests from an empty membership list.

Verified in Chromium using `demo@gateloom.test`: the healthy Google-only mapping
shows **All Synced**, removing the mapping shows **No Syncs**, and restoring it
returns to **All Synced**. A fresh Dashboard visit also displays the correct
sidebar status. The demo mapping was restored. Seven sidebar regression tests,
the existing Dashboard and Google panel tests (16 total), TypeScript, and
changed-file lint checks passed. The legacy External Groups page query issue
described above was subsequently fixed; see the UI scope and roster regression below.

## Fresh connected-provider registration regression

Using the local demo account in real Chromium, temporarily reserved the existing
sample registration without deleting its mappings, sync history, or Pulumi state.
Started with no visible Google registration and **Connected Providers: 0**.
Registered `docs@gateloom.test` through the UI and verified **Connected Providers:
1 — Google** on both External Groups and Dashboard, with zero mapped relationships.
Duplicate registration left one target. Mapping the demo group applied membership
successfully; removing it cleared managed membership while Google remained a
connected provider. Restored the original registration and healthy mapping, and
removed the temporary registration records and emptied Pulumi stack.

The shared dashboard summary now returns provider names, registered external
group count, and visible mapping count. Both pages use that summary, and the
Dashboard group query no longer mixes fields from other tenant schemas.
Google registration/mapping changes invalidate the shared summary immediately.
34 frontend tests and five Google tenant/schema tests passed, along with
TypeScript and changed-file lint. The reusable browser regression also now
contains connected-provider assertions; the fresh-registration checks above were
executed against the running demo browser.

The connected-provider regression also exposed a Dashboard group-list error:
the database fetch rejected `externalAccesses` as an unknown field. This was
subsequently fixed by the relationship metadata repair below. The legacy External
Groups tenant query remains separate from these fixes.

## Dashboard group-list metadata repair

`V20260831000500` recreated group-owned foreign keys and discarded their
pg_graphql comments. That removed `Group.externalAccesses` from the live database
schema. New migration `V20261013000000` restores its `local_name` and the modeled
`group` names on external accesses, access requests, and tenant asset policies.
Applied only the new metadata migration to the local demo database; existing
Flyway history remains untouched.

Verified the exact Dashboard query using the non-admin demo session: it returns
Google Mock Demo, one member, and Sample Docs Access with `HEALTHY` status.
Dashboard and Groups both render the group and its sync status in Chromium.
`GroupRelationshipMetadataTest` passes against real local PostgreSQL: it removes
the comments in a transaction, reproduces the missing-field error, applies the
migration, and verifies nested members and external access resolve correctly.
All temporary fixtures and deliberately removed comments are rolled back.

The simulation checks Gateloom's workflow and ownership rules. It does not verify
Google OAuth delegation, the real Google provider's API behavior, or Docs/Drive
sharing policies. Other integrations were covered by the standard regression
suites, not live provider browser tests.

## Repeating the browser regression

See [local simulation and browser regression setup](GOOGLE_GROUPS.md).
The reusable test is
[`GoogleGroupsSimulationE2ETest.kt`](../backend/src/test/kotlin/com/example/e2e/GoogleGroupsSimulationE2ETest.kt).
It is opt-in and requires an unused sample-group registration.

## Published snapshot regression — 2026-10-16

Gateloom now uses the published stack-tip `0.1.0-SNAPSHOT` plugin/runtime APIs.
The distribution build and backend checks ran with `REMOTE_REPOSITORIES_ONLY=true`.
Retired UUID connection helpers and explicit Node-selection arguments were removed.
Viaduct now handles connection cursors and each nested field's arguments; the runtime
handles selective Node batching. Persistence lookups exhaust provider pages.

The browser regression also reproduced a schema-split failure in policy summaries:
PostgREST cannot embed `core.external_groups` from provider-schema membership queries.
Summaries now read `core.external_group_accesses` and its core-owned external groups
in one query. This includes all provider types and retains sync-error enrichment.
A regression checks the owning schema, caller JWT, grouping and error information.

| Check | Result |
| --- | --- |
| Published-snapshot distribution build | Passed |
| Application backend suite | 109 passed, 2 opt-in tests skipped |
| Support and Google module suites | 13 passed |
| HBM metadata and schema generation | 14 passed |
| Production upgrade and tenant-schema migration | 3 passed |
| Frontend suite | 73 passed |
| TypeScript and broad-failure-catch source check | Passed |
| Full Chromium Google simulation workflow | Passed |

The browser run used a disposable copy of the local database, separate Auth/REST
services, temporary backend/frontend ports, and isolated local Pulumi state.
It verified registration/idempotency, connected-provider counts before mapping,
automatic sync, unchanged preview, overlapping mappings, viewer denial, identity
failure/retry, final membership removal and unrelated-provider queue isolation.
The existing demo registration was not modified. The E2E task now has a 1 GiB heap
because discovery exceeded Gradle's default 512 MiB in one attempt.

## UI scope and roster regression — 2026-10-16

External Groups now requests GitHub, Discord and Google Workspace data from their
respective scoped endpoints. Discovery queries and mutations use those endpoints too.
Each provider's controls use its own EDITOR permission, and a failed provider query
leaves other providers available while displaying the error. The shared group selector
retains its separate default-scoped pagination.

The dashboard uses a dedicated group-card query that requests membership IDs without
person details. External Groups checks the existing default-tenant EDITOR permission
before including person records in its group query. Viewers retain group names and
provider cards; View Users explains the missing permission. Person RLS is unchanged.

All 77 frontend tests passed, along with TypeScript, changed-file ESLint and a production
frontend build. The broad-failure-catch source check passed. The full Chromium/Pulumi
Google simulation regression passed again against a disposable database copy (69 seconds
in the browser workflow, 86 seconds including Gradle). It now checks successful Dashboard
and per-provider GraphQL responses for both a non-admin Google editor and a viewer, each
with only default-tenant VIEWER access. Active group cards render for both accounts.
Neither `FieldUndefined` nor missing `personCollection` errors appeared in backend logs.
Registration, mapping, preview, overlap, viewer denial, identity failure/retry, final
removal and unrelated queue isolation all remained green. Temporary services and state
were removed; the existing demo registration was preserved.

## Security hardening and release checks — 2026-10-16

Identity changes now replace the query client and remount page state. The request token
changes before the next identity's queries mount. Saved impersonation tokens identify
the originating administrator and are discarded on logout, account change, or ownership
mismatch. Seven regressions cover cached rosters, page state, entering/leaving
impersonation, late requests, stale session initialization and token refresh.

The schema migration now rewrites 13 exact application function signatures, with
restricted search paths. It preserves function owners, SECURITY DEFINER/INVOKER modes
and EXECUTE grants; unrelated functions and overloads remain unchanged. API roles cannot
create objects in trusted schemas. The upgrade regression verifies these properties.
The two already-deployed September migrations were recovered byte-for-byte from the
live deployment commit so Flyway can validate the production history without repair.

Validation passed: 84 frontend tests, full frontend lint/TypeScript/build, backend
application/support/Google suites, HBM/schema generation, production upgrade and tenant
schema tests, broad-failure-catch policy, and remote-only distribution build. The full
Chromium/Pulumi Google regression passed again (70-second browser workflow), including
same-tab editor-to-viewer logout/login with the provider response deliberately held:
no cached editor controls or data appeared while the viewer's request was pending.
The existing simulation registration was preserved.

Production release `4ce0b17` completed on October 16, 2026, after stopping the backend
and embedded worker, taking a final backup and applying all three pending Flyway
migrations through Render's pre-deploy command. All 25 moved tables retain RLS;
anonymous GraphQL wrapper execution and API-role schema creation are denied.
Maintenance mode was disabled after database checks passed. Public health/configuration,
frontend delivery and unauthenticated provider-query rejection passed. Full GitHub CI,
including upgrade and browser checks, passed. See the
[release record](TENANT_MODULES.md#production-release--2026-10-16) for deployment IDs
and the temporary automatic-deployment hold.


The signed-in production regression subsequently exposed timeouts on dashboard, People
and Groups reads. Backend hotfix `c3f7189` and Flyway migration `20261016000000` exclude
explicit system-catalog reflection while preserving implicit catalog precedence,
SECURITY INVOKER and RLS. The same production queries then completed without errors
in 0.6–1.22 seconds. Signed-in Chromium checks passed for dashboard, People, Groups
and External Groups, including provider queries. The diagnostic browser made no
provider or membership changes, and its temporary authentication session was revoked.
