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

## Schema Model and Review Diff

`./gradlew hibernateSchemaSnapshot` builds a convention-based Hibernate model from Viaduct's
assembled GraphQL schema and writes a Liquibase snapshot under `build/schema-diff/`.

`./gradlew hibernateSchemaDiff` compares that model with local PostgreSQL and writes
`build/schema-diff/hibernate-review.postgresql.sql`. It is explicit-only, scoped to the modeled
tables, and never applies SQL or writes into `schema/migrations/core/`. Override the target with
the `schemaDiffUrl`, `schemaDiffUser`, and `schemaDiffPassword` Gradle properties.

`./gradlew schemaGenerationIntegrationTest` starts local Supabase, generates fixture tables and
relationships from GraphQL, enables default-deny RLS, and queries them through pg_graphql.

Snapshot diffing cannot reliably detect renames. Treat this output as a draft for human review,
confirm every reported removal is intentional, and convert accepted changes into a normal
Flyway migration. Never apply the generated Liquibase SQL directly.

Foreign keys to Supabase `auth.users`, database defaults, unique constraints, and pg_graphql
comments remain Flyway-owned because they are outside the generated local object model.
Liquibase may report them, including spurious UUID defaults on relationship columns; those
reports are review noise unless the GraphQL design explicitly changes.

## Production Schema Upgrade Verification

`./gradlew productionSchemaUpgradeIntegrationTest` is the deployment gate for schema conversion
migrations. It refuses non-local JDBC URLs, creates a uniquely named disposable database, applies
Flyway through `V20260730000000`, seeds linked production-shaped data, applies later migrations,
and verifies data preservation, constraints, RLS helpers, post-upgrade writes, and pg_graphql.

The migration directory must include the production baseline and the candidate migrations. To
verify a branch that has not yet rebased onto `main`, set `MIGRATION_UPGRADE_MIGRATIONS_DIR` to a
temporary directory containing the exact `origin/main` migrations plus the candidates. The test
drops its database on completion unless `MIGRATION_UPGRADE_KEEP_DATABASE=true` is set for a
review-only Hibernate diff.
