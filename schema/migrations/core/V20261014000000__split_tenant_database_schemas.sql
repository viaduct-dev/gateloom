-- Move existing table objects without copying rows or rebuilding constraints.
-- Requires a coordinated release: stop old application writers before this migration.
-- Flyway runs this file in one transaction. A lock timeout rolls the entire move back.
SET LOCAL lock_timeout = '10s';

CREATE SCHEMA IF NOT EXISTS core;
REVOKE CREATE ON SCHEMA core FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA core TO authenticated, service_role;
COMMENT ON SCHEMA core IS '@graphql({"inflect_names": true})';
CREATE SCHEMA IF NOT EXISTS github;
REVOKE CREATE ON SCHEMA github FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA github TO authenticated, service_role;
COMMENT ON SCHEMA github IS '@graphql({"inflect_names": true})';
CREATE SCHEMA IF NOT EXISTS asana;
REVOKE CREATE ON SCHEMA asana FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA asana TO authenticated, service_role;
COMMENT ON SCHEMA asana IS '@graphql({"inflect_names": true})';
CREATE SCHEMA IF NOT EXISTS discord;
REVOKE CREATE ON SCHEMA discord FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA discord TO authenticated, service_role;
COMMENT ON SCHEMA discord IS '@graphql({"inflect_names": true})';
CREATE SCHEMA IF NOT EXISTS google;
REVOKE CREATE ON SCHEMA google FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA google TO authenticated, service_role;
COMMENT ON SCHEMA google IS '@graphql({"inflect_names": true})';
CREATE SCHEMA IF NOT EXISTS buffer;
REVOKE CREATE ON SCHEMA buffer FROM PUBLIC, anon, authenticated;
GRANT USAGE ON SCHEMA buffer TO authenticated, service_role;
COMMENT ON SCHEMA buffer IS '@graphql({"inflect_names": true})';

CREATE TEMP TABLE gateloom_table_placement (
    table_name text PRIMARY KEY,
    schema_name text NOT NULL
) ON COMMIT DROP;
INSERT INTO gateloom_table_placement VALUES
        ('access_requests', 'core'),
        ('audit_events', 'core'),
        ('external_group_accesses', 'core'),
        ('external_groups', 'core'),
        ('external_identities', 'core'),
        ('group_members', 'core'),
        ('groups', 'core'),
        ('import_requests', 'core'),
        ('onboarding_requests', 'core'),
        ('persons', 'core'),
        ('sync_jobs', 'core'),
        ('tenant_asset_policies', 'core'),
        ('tenant_assets', 'core'),
        ('github_org_groups', 'github'),
        ('github_org_memberships', 'github'),
        ('github_team_groups', 'github'),
        ('github_team_memberships', 'github'),
        ('asana_project_groups', 'asana'),
        ('asana_project_memberships', 'asana'),
        ('discord_org_groups', 'discord'),
        ('discord_org_memberships', 'discord'),
        ('discord_server_role_groups', 'discord'),
        ('discord_server_role_memberships', 'discord'),
        ('google_org_groups', 'google'),
        ('google_org_memberships', 'google');

DO $move$
DECLARE
    placement record;
BEGIN
    -- Fail closed on missing source tables or pre-existing destination objects.
    -- Flyway history, auth, storage, extension objects and unrelated tables stay in place.
    FOR placement IN SELECT * FROM gateloom_table_placement ORDER BY schema_name, table_name LOOP
        IF to_regclass(format('public.%I', placement.table_name)) IS NULL THEN
            RAISE EXCEPTION 'Missing source table public.%', placement.table_name;
        END IF;
        IF to_regclass(format('%I.%I', placement.schema_name, placement.table_name)) IS NOT NULL THEN
            RAISE EXCEPTION 'Destination %.% already exists', placement.schema_name, placement.table_name;
        END IF;
        EXECUTE format('ALTER TABLE public.%I SET SCHEMA %I', placement.table_name, placement.schema_name);
    END LOOP;
END
$move$;

-- The function search paths below must not contain a schema writable by an API caller.
REVOKE CREATE ON SCHEMA public FROM PUBLIC, anon, authenticated;
DO $trusted_schemas$
DECLARE
    schema_name text;
    caller_role text;
BEGIN
    FOREACH schema_name IN ARRAY ARRAY['pg_catalog', 'core', 'google', 'public', 'auth'] LOOP
        FOREACH caller_role IN ARRAY ARRAY['anon', 'authenticated'] LOOP
            IF has_schema_privilege(caller_role, schema_name, 'CREATE') THEN
                RAISE EXCEPTION 'Untrusted CREATE privilege for % on schema %', caller_role, schema_name;
            END IF;
        END LOOP;
    END LOOP;
END
$trusted_schemas$;

-- FKs, policies, table grants, comments, triggers and owned sequences retain their object
-- identities during SET SCHEMA. Only these application-owned, text-bodied functions
-- reference the moved tables. Resolve exact signatures; never rewrite unrelated public
-- functions, overloads, or extension functions. Auth-only functions keep their existing paths.
CREATE TEMP TABLE gateloom_function_placement (
    signature text PRIMARY KEY,
    search_path text NOT NULL
) ON COMMIT DROP;
INSERT INTO gateloom_function_placement VALUES
    ('public.is_group_member(uuid)', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.has_tenant_permission(text,text)', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.check_tenant_permission_for_user(uuid,text,text)', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.add_owner_to_group()', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.sync_admin_group_membership()', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.sync_oauth_identity_to_external()', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.create_person_for_new_user()', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.check_external_group_type(uuid,text)', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.check_membership_type(uuid,text)', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.check_membership_group_type(uuid,text)', 'pg_catalog, core, public, auth, pg_temp'),
    ('public.register_google_group(text,text,text,text)', 'pg_catalog, core, google, public, auth, pg_temp'),
    ('public.create_google_group_membership(uuid,uuid)', 'pg_catalog, core, google, public, auth, pg_temp'),
    ('public.delete_google_group_membership(uuid)', 'pg_catalog, core, google, public, auth, pg_temp');

DO $functions$
DECLARE
    fn record;
    function_oid oid;
    placement record;
    definition text;
BEGIN
    FOR fn IN SELECT * FROM gateloom_function_placement ORDER BY signature LOOP
        function_oid := to_regprocedure(fn.signature);
        IF function_oid IS NULL THEN
            RAISE EXCEPTION 'Missing application function %', fn.signature;
        END IF;
        IF EXISTS (
            SELECT 1 FROM pg_depend d
            WHERE d.classid = 'pg_proc'::regclass AND d.objid = function_oid AND d.deptype = 'e'
        ) THEN
            RAISE EXCEPTION 'Refusing to rewrite extension-owned function %', fn.signature;
        END IF;
        definition := pg_get_functiondef(function_oid);
        FOR placement IN SELECT * FROM gateloom_table_placement ORDER BY length(table_name) DESC LOOP
            definition := regexp_replace(
                definition,
                '\mpublic\.' || placement.table_name || '\M',
                format('%I.%I', placement.schema_name, placement.table_name), 'g'
            );
        END LOOP;
        EXECUTE definition;
        -- Preserve owner, SECURITY DEFINER/INVOKER, EXECUTE grants and other settings.
        EXECUTE format('ALTER FUNCTION %s SET search_path = %s', function_oid::regprocedure, fn.search_path);
    END LOOP;
END
$functions$;

GRANT USAGE ON SCHEMA graphql TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION graphql.resolve(text, jsonb, text, jsonb) TO authenticated, service_role;

-- One HTTP request can traverse all authorized schemas. SECURITY INVOKER is essential:
-- PostgREST has already applied the caller role and JWT claims before entering this function.
CREATE FUNCTION public.gateloom_graphql(
    query text,
    variables jsonb DEFAULT '{}'::jsonb,
    "operationName" text DEFAULT NULL,
    extensions jsonb DEFAULT NULL
) RETURNS jsonb
LANGUAGE sql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, core, github, asana, discord, google, buffer, public, extensions, pg_temp
AS $graphql$
    SELECT graphql.resolve(
        query := query,
        variables := variables,
        "operationName" := "operationName",
        extensions := extensions
    );
$graphql$;
REVOKE ALL ON FUNCTION public.gateloom_graphql(text, jsonb, text, jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.gateloom_graphql(text, jsonb, text, jsonb) TO authenticated, service_role;

-- PostgREST exposes REST operations in the explicitly configured schemas. This role-level
-- setting is transactional and takes effect when PostgREST reloads its configuration.
ALTER ROLE authenticator SET pgrst.db_schemas = 'public, graphql_public, core, github, asana, discord, google, buffer';
NOTIFY pgrst, 'reload config';
NOTIFY pgrst, 'reload schema';
