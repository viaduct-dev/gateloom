-- Flyway history is operational metadata, not part of the application API.
-- Keep it inaccessible through PostgREST and pg_graphql while allowing Flyway
-- itself (the database owner) to manage it.

REVOKE ALL ON TABLE public.flyway_schema_history FROM PUBLIC, anon, authenticated;

COMMENT ON TABLE public.flyway_schema_history IS E'@graphql({"totally_hidden": true})';
