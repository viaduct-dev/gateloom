-- Toy "before" state for the schema-diff spike. Deliberately minimal and isolated from the
-- real schema/migrations/core/ history — see the design doc's "Toy Table First" plan.
create table widgets (
    id uuid primary key not null,
    name text not null
);
