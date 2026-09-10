# Design Remediation Slate

Status: schema-backed remediation implemented; application-level workflow gaps
are recorded explicitly below.

Scope: the Gateloom backend, core migrations, frontend regression coverage, and
the Viaduct persistence integration already present in this worktree. Union
support remains deliberately out of scope.

## Objective

Make the modeled persistence relationships, RLS boundaries, and migration paths
safe for both fresh databases and existing production-shaped databases without
introducing database APIs that are absent from the GraphQL schema.

## Design rule

Flyway SQL in this change is limited to schema-backed constraints, indexes, RLS
policies, data repair required before a constraint is installed, and the grant /
GraphQL visibility settings needed to keep operational migration metadata out of
the public API. The change does not add RPCs, views, validation triggers,
synchronization triggers, or metadata tables. Cross-row workflow checks and
provider synchronization remain explicit Kotlin operations.

## Invariants

1. Modeled relationships are enforced by foreign keys and uniqueness constraints.
2. RLS remains the database boundary for table visibility and direct writes.
3. Access-request approval is an application-managed, compare-and-swap workflow;
   retries are idempotent, but the separate GraphQL writes are not one database
   transaction.
4. Fresh and existing production-shaped databases can reach the same schema.
5. Nested persistence connections preserve pagination and selection shape.
6. Authorization checks use bounded/batched reads rather than one request per
   returned group.

## Work sequence

### 1. Establish schema-backed integrity

- Repair legacy nullable group creators from a surviving identity before making
  `groups.created_by` non-null.
- Restore restrictive creator foreign-key behavior.
- Add uniqueness for one external grant per group/external group and one pending
  access request per group/external group.
- Use inline RLS policies for provider subtype visibility and writes.

### 2. Keep approval in the application layer

- Validate supported provider permissions in the Kotlin service.
- Keep the existing compare-and-swap status transition and explicit parent/child,
  sync-job, and audit writes.
- Keep retry behavior explicit; do not hide the workflow behind a database RPC.

Atomic approval across all GraphQL writes remains a separate design item. Solving it
requires a schema-backed transaction boundary or a durable outbox model and must
not be smuggled in as a handwritten database procedure.

### 3. Close authorization gaps

- Keep provider subtype policies aligned with their modeled parent visibility.
- Make group visibility for request review an inline relation in the RLS policy.
- Keep admin authorization in resolver and schema paths.

### 4. Make migrations production-safe

- Distinguish an empty database from an existing database without Flyway history.
- Support the legacy creator repair before the non-null constraint.
- Verify the full migration history and production-shaped data preservation.
- Delete group-owned relational rows with schema-backed FK actions while retaining
  import history through its nullable result reference.

### 5. Preserve runtime/persistence behavior

- Batch group authorization reads.
- Forward nested connection pagination, filtering, ordering, and variables.
- Keep provider parent and subtype writes explicit in the client.

## Acceptance criteria

- No migration in this remediation creates an RPC, view, or trigger for
  application workflow behavior.
- Direct requester identity forgery is rejected by the existing RLS insert
  policy, and duplicate pending requests are rejected by the unique index.
- GraphQL approval rejects unsupported legacy permissions before changing state.
- Approved requests create the expected parent/child grant, sync job, and audit
  event through the Kotlin workflow.
- Fresh and production-upgrade migration tests pass.
- A legacy null creator is repaired before `created_by NOT NULL` is installed.
- A single group delete removes group-owned rows through FK actions and clears
  the nullable import result reference.
- Nested connection and frontend regression tests pass.

## Explicit remaining limitation

Approval side effects are still multiple authenticated GraphQL writes. A failure
after the status transition can leave retryable partial work; this slate does
not claim database-level atomic approval because implementing that would require
an approved schema-backed transaction design.

## Evidence log

- `./gradlew compileKotlin compileTestKotlin --no-daemon` — passed.
- `./gradlew test --tests com.example.Phase4AccessRequestTest --no-daemon` —
  passed (22 tests).
- `./gradlew productionSchemaUpgradeIntegrationTest --no-daemon` — passed (2
  tests, including fresh and production-upgrade paths).
- `./gradlew test --no-daemon` — passed.
- `./gradlew productionSchemaUpgradeIntegrationTest
  -Dproduction.schema.upgrade.test.enabled=true --no-daemon` — passed (fresh and
  production-shaped databases).
- `npm test -- --run` — passed (60 tests).
- `npm run lint` — passed.

The Flyway-history protection is represented by the migration's grant revocation
and GraphQL hiding. No Kotlin or shell post-migration SQL hook remains; enabling
RLS on Flyway's own history table was intentionally not added because Flyway's
history lock makes that an unsafe in-migration operation.
