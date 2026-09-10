-- Give every locally persisted GraphQL Node the same database ID shape:
-- a UUID primary key named _uuid_id and a generated Viaduct GlobalID named id.
--
-- PostgreSQL keeps primary keys, foreign keys, policies, and indexes attached to
-- the same column when it is renamed, so this migration does not rebuild them.

DO $migration_preflight$
DECLARE
    table_name TEXT;
BEGIN
    IF to_regprocedure('public.encode_global_id(text,text)') IS NULL THEN
        RAISE EXCEPTION 'Expected public.encode_global_id(text,text)';
    END IF;

    FOREACH table_name IN ARRAY ARRAY[
        'access_requests',
        'group_members',
        'import_requests',
        'onboarding_requests',
        'tenant_assets',
        'tenant_asset_policies'
    ]
    LOOP
        IF NOT EXISTS (
            SELECT 1
            FROM pg_attribute
            WHERE attrelid = ('public.' || table_name)::regclass
              AND attname = 'id'
              AND atttypid = 'uuid'::regtype
              AND NOT attisdropped
        ) OR EXISTS (
            SELECT 1
            FROM pg_attribute
            WHERE attrelid = ('public.' || table_name)::regclass
              AND attname = '_uuid_id'
              AND NOT attisdropped
        ) THEN
            RAISE EXCEPTION 'public.% is not in the expected pre-conversion shape', table_name;
        END IF;
    END LOOP;
END
$migration_preflight$;

ALTER TABLE public.access_requests RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.access_requests ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('AccessRequest', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.access_requests._uuid_id IS E'@primaryKey\n@omit';

ALTER TABLE public.group_members RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.group_members ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('GroupMember', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.group_members._uuid_id IS E'@primaryKey\n@omit';

ALTER TABLE public.import_requests RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.import_requests ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('ImportRequest', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.import_requests._uuid_id IS E'@primaryKey\n@omit';

ALTER TABLE public.onboarding_requests RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.onboarding_requests ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('OnboardingRequest', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.onboarding_requests._uuid_id IS E'@primaryKey\n@omit';

ALTER TABLE public.tenant_assets RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.tenant_assets ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('TenantAsset', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.tenant_assets._uuid_id IS E'@primaryKey\n@omit';

ALTER TABLE public.tenant_asset_policies RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.tenant_asset_policies ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('TenantAssetPolicy', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.tenant_asset_policies._uuid_id IS E'@primaryKey\n@omit';

-- These PL/pgSQL functions store column references as source text, unlike
-- constraints and policies. Recreate their latest definitions against the
-- renamed tenant_assets UUID primary key.
CREATE OR REPLACE FUNCTION public.has_tenant_permission(
    tenant TEXT,
    required_permission TEXT
)
RETURNS BOOLEAN AS $$
DECLARE
    permission_rank INT;
    required_rank INT;
BEGIN
    SELECT MAX(CASE
        WHEN tap.permission = 'REQUESTER' THEN 1
        WHEN tap.permission = 'VIEWER'    THEN 2
        WHEN tap.permission = 'EDITOR'    THEN 3
        WHEN tap.permission = 'OWNER'     THEN 4
        ELSE 0
    END) INTO permission_rank
    FROM public.tenant_asset_policies tap
    JOIN public.tenant_assets ta ON ta._uuid_id = tap.tenant_asset_id
    JOIN public.group_members gm ON gm.group_id = tap.group_id
    JOIN public.persons p ON p._uuid_id = gm.person_id
    WHERE ta.tenant_name = tenant
      AND p.auth_user_id = auth.uid();

    required_rank := CASE required_permission
        WHEN 'REQUESTER' THEN 1
        WHEN 'VIEWER'    THEN 2
        WHEN 'EDITOR'    THEN 3
        WHEN 'OWNER'     THEN 4
        ELSE 99
    END;

    RETURN COALESCE(permission_rank, 0) >= required_rank;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

CREATE OR REPLACE FUNCTION public.check_tenant_permission_for_user(
    p_user_id UUID,
    p_tenant TEXT,
    p_required_permission TEXT
)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
STABLE
AS $$
DECLARE
    permission_rank INT;
    required_rank INT;
    v_is_admin BOOLEAN;
BEGIN
    SELECT COALESCE(
        (raw_app_meta_data ->> 'is_admin')::boolean,
        false
    ) INTO v_is_admin
    FROM auth.users
    WHERE id = p_user_id;

    IF v_is_admin THEN
        RETURN true;
    END IF;

    SELECT MAX(CASE
        WHEN tap.permission = 'REQUESTER' THEN 1
        WHEN tap.permission = 'VIEWER'    THEN 2
        WHEN tap.permission = 'EDITOR'    THEN 3
        WHEN tap.permission = 'OWNER'     THEN 4
        ELSE 0
    END) INTO permission_rank
    FROM public.tenant_asset_policies tap
    JOIN public.tenant_assets ta ON ta._uuid_id = tap.tenant_asset_id
    JOIN public.group_members gm ON gm.group_id = tap.group_id
    JOIN public.persons p ON p._uuid_id = gm.person_id
    WHERE ta.tenant_name = p_tenant
      AND p.auth_user_id = p_user_id;

    required_rank := CASE p_required_permission
        WHEN 'REQUESTER' THEN 1
        WHEN 'VIEWER'    THEN 2
        WHEN 'EDITOR'    THEN 3
        WHEN 'OWNER'     THEN 4
        ELSE 99
    END;

    RETURN COALESCE(permission_rank, 0) >= required_rank;
END;
$$;
