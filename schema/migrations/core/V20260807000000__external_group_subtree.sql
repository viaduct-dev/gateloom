-- ExternalGroup is now a @subtree type (served directly through pg_graphql, like Group/
-- GroupMember/ExternalGroupAccess). Rename its pg_graphql-generated type so it matches the
-- Viaduct GRT name — same treatment as V20260707000000__enable_pg_graphql.sql gave the other
-- three subtree types, added separately because that migration has already run in production
-- and Flyway rejects edits to already-applied files.
COMMENT ON TABLE public.external_groups IS E'@graphql({"name": "ExternalGroup"})';
