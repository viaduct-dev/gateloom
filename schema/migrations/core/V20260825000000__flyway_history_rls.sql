-- Flyway creates and owns public.flyway_schema_history itself — it's not one of our own
-- CREATE TABLE migrations — so it never went through the RLS-enable step every other table in
-- this schema gets, and it inherited Supabase's default anon/authenticated grants (full
-- SELECT/INSERT/UPDATE/DELETE/TRUNCATE) like any other newly created public table. The result:
-- any caller with just the anon key — no login, no JWT — can read the entire migration history
-- (every filename, checksum, and timestamp) and can INSERT/UPDATE/DELETE/TRUNCATE it, via both
-- PostgREST and pg_graphql. Confirmed exploitable locally with only the publishable key:
--   curl $SUPABASE_URL/rest/v1/flyway_schema_history?select=*
--   curl $SUPABASE_URL/graphql/v1 -d '{"query":"{ flywaySchemaHistoryCollection { edges { node { version } } } } "}'
--
-- Nothing in the application ever needs to read or write this table over the API — Flyway
-- itself connects directly via JDBC as a role that bypasses RLS, so none of this affects
-- migrations.

REVOKE ALL ON TABLE public.flyway_schema_history FROM PUBLIC, anon, authenticated;

-- Belt and suspenders: keep it out of the GraphQL schema entirely, independent of grants/RLS.
COMMENT ON TABLE public.flyway_schema_history IS E'@graphql({"totally_hidden": true})';

-- Flyway holds a lock on its history table until this migration finishes, so
-- enabling RLS is applied by the post-migration security step instead of here.
