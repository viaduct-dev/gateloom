-- Tooling created this migration-history table in the exposed public schema. It is not part of
-- Gateloom's API, and database migration tooling connects with a role that does not need the
-- Supabase anon/authenticated grants.
DO $$
BEGIN
    IF to_regclass('public.schema_migrations') IS NOT NULL THEN
        REVOKE ALL ON TABLE public.schema_migrations FROM PUBLIC, anon, authenticated;
        ALTER TABLE public.schema_migrations ENABLE ROW LEVEL SECURITY;
        COMMENT ON TABLE public.schema_migrations IS E'@graphql({"totally_hidden": true})';
    END IF;
END
$$;
