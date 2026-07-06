# Viaduct Template Backend

A Viaduct-based GraphQL backend service that sits between the React frontend and Supabase database.

## Architecture

This backend uses [Viaduct](https://github.com/airbnb/viaduct), a composable GraphQL server in Kotlin, to provide a GraphQL layer that:
- Abstracts Supabase implementation details
- Provides strongly-typed GraphQL schema
- Enables efficient batch resolution (N+1 query prevention)
- Supports modular schema organization

## Requirements

- Java JDK 21
- Environment variables for Supabase:
  - `SUPABASE_URL`: Your Supabase project URL
  - `SUPABASE_ANON_KEY`: Your Supabase anonymous key

## Quick Start

### 1. Set environment variables

```bash
export SUPABASE_URL=https://your-project.supabase.co
export SUPABASE_ANON_KEY=your-anon-key
```

### 2. Build and run

```bash
./gradlew run
```

The server will start on `http://localhost:8080`.

### 3. Access GraphiQL

Open your browser to [http://localhost:8080/graphiql](http://localhost:8080/graphiql)

### 4. Try Example Queries

#### Get Supabase configuration (public)

```graphql
query {
  supabaseConfig {
    url
    anonKey
  }
}
```

#### Get all groups (authenticated)

```graphql
query {
  groups {
    id
    name
    description
  }
}
```

#### Create a group (authenticated)

```graphql
mutation {
  createGroup(input: {
    name: "My Group"
    description: "Optional description"
  }) {
    id
    name
  }
}
```

## Project Structure

```
backend/
├── src/main/
│   ├── kotlin/                 # Application, resolvers, services
│   │   └── com/viaduct/
│   │       ├── Application.kt  # Ktor entry point
│   │       ├── SupabaseClient.kt # Supabase integration
│   │       └── resolvers/      # GraphQL resolvers
│   └── viaduct/schema/         # GraphQL schema definitions (.graphqls)
└── build.gradle.kts            # Build configuration
```

## Development

### Build the project

```bash
./gradlew build
```

### Run tests

```bash
./gradlew test
```

### Clean build

```bash
./gradlew clean build
```

## Key Concepts

- **GlobalIDs**: Base64-encoded identifiers combining type name and internal ID
- **Scopes**: `@scope(to: ["default"])` for authenticated, `@scope(to: ["public"])` for unauthenticated
- **Resolvers**: Extend generated base classes and implement `resolve()` method
- **Authentication**: JWT token passed via `Authorization` header, creates authenticated Supabase client

## Adding New Features

See [IMPLEMENTING_A_RESOURCE.md](../docs/IMPLEMENTING_A_RESOURCE.md) for a complete guide to adding new resources.

## Schema Diff Spike (`./gradlew schemaDiff`)

`backend/spike/schema-diff/` is a spike for generating migration SQL from the GraphQL schema
using jOOQ's `Meta.migrateTo()` (see `SchemaDiffTask.kt`, `DesiredSchemaParser.kt`,
`DesiredDdlRenderer.kt` under `buildSrc/`). It diffs a toy `@table`-annotated schema fixture
against a scoped "before" migration file and writes review-only output to
`build/schema-diff/review.sql` — it never touches `schema/migrations/core/` and is not wired
into the normal build.

**Known limitation: it cannot detect renames.** `Meta.migrateTo()` compares two schema
snapshots with no history between them, so a renamed table or column is indistinguishable from
"one dropped, an unrelated one added" — jOOQ's own docs state this plainly: the algorithm
"cannot detect renamings ... or object relocations between containers — only additions,
removals, and property changes." This isn't a bug or a missing config flag (checked
`MigrationConfiguration`'s options directly — none control rename detection); it's inherent to
snapshot-diffing, and other schema-diff tools (Liquibase's `diff-changelog`, etc.) have the
same limitation for the same reason.

This project has 18 real `RENAME COLUMN`/`RENAME TO` statements in its own migration history
(e.g. `groups.id → groups._uuid_id` in `V20260703000000__encode_node_ids.sql`). Run against
that kind of change, `migrateTo()` reports it as a drop-and-add pair — destructive, data-losing
SQL that doesn't match what the real migration actually did. `SchemaDiffGoldenTest` has a test
that reproduces this exact case against the real jOOQ interpreter.

**Practical implication:** treat this tool's output as a draft for a human to review, always —
never auto-apply it, and specifically double-check any `drop table`/`drop column` in its output
to confirm it's an intentional removal and not a rename or an incompletely-modeled
desired-state table. If rename-safety becomes a real need, the fix is tracking intent
explicitly (e.g. a `@renamedFrom("old_name")` directive) rather than trying to infer it from
two snapshots after the fact.
