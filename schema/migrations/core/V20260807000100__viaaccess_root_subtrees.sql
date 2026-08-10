-- Person/SyncJob/ExternalIdentity are now @subtree types (served directly through
-- pg_graphql, like Group/GroupMember/ExternalGroupAccess/ExternalGroup). Same two-part
-- treatment those types already got:
--   1. Rename each pg_graphql-generated type so it matches the Viaduct GRT name
--      (V20260707000000__enable_pg_graphql.sql).
--   2. Encode Viaduct GlobalIDs directly into the database via a generated `id` column,
--      so SubtreeClient doesn't need to re-encode UUIDs after fetching from pg_graphql
--      (V20260703000000__encode_node_ids.sql; reuses the encode_global_id() function it
--      created).
--
-- sync_jobs and external_identities have no incoming FKs referencing their id at all, and
-- no function/policy anywhere reads their id column directly (only FK *declarations*
-- reference persons(id)/etc, never sync_jobs(id)/external_identities(id)) — so those two
-- tables need only the mechanical rename+generated-column treatment.
--
-- persons is different: it's joined through by is_group_member() and
-- has_tenant_permission() — the two RLS helper functions nearly every table's row-level
-- security depends on — plus sync_admin_group_membership(), sync_oauth_identity_to_external(),
-- add_owner_to_group(), and the onboarding_requests_own policy. All of these are redefined
-- below to use _uuid_id, mirroring the exact treatment V20260703000000 gave
-- add_owner_to_group()/sync_admin_group_membership() for groups._uuid_id.

-- Fail closed if the deployed schema is not the expected V20260730000000 shape. This
-- prevents a partial or repeated conversion from renaming the wrong columns.
DO $migration_preflight$
BEGIN
    IF to_regprocedure('public.encode_global_id(text,text)') IS NULL THEN
        RAISE EXCEPTION 'Expected public.encode_global_id(text,text) from V20260703000000';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.groups'::regclass
          AND attname = '_uuid_id'
          AND atttypid = 'uuid'::regtype
          AND NOT attisdropped
    ) THEN
        RAISE EXCEPTION 'Expected public.groups._uuid_id UUID from V20260703000000';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.persons'::regclass
          AND attname = 'id'
          AND atttypid = 'uuid'::regtype
          AND NOT attisdropped
    ) OR EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.persons'::regclass
          AND attname = '_uuid_id'
          AND NOT attisdropped
    ) THEN
        RAISE EXCEPTION 'public.persons is not in the expected pre-conversion shape';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.sync_jobs'::regclass
          AND attname = 'id'
          AND atttypid = 'uuid'::regtype
          AND NOT attisdropped
    ) OR EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.sync_jobs'::regclass
          AND attname = '_uuid_id'
          AND NOT attisdropped
    ) THEN
        RAISE EXCEPTION 'public.sync_jobs is not in the expected pre-conversion shape';
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.external_identities'::regclass
          AND attname = 'id'
          AND atttypid = 'uuid'::regtype
          AND NOT attisdropped
    ) OR EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.external_identities'::regclass
          AND attname = '_uuid_id'
          AND NOT attisdropped
    ) THEN
        RAISE EXCEPTION 'public.external_identities is not in the expected pre-conversion shape';
    END IF;
END
$migration_preflight$;

COMMENT ON TABLE public.persons IS E'@graphql({"name": "Person"})';
COMMENT ON TABLE public.sync_jobs IS E'@graphql({"name": "SyncJob"})';
COMMENT ON TABLE public.external_identities IS E'@graphql({"name": "ExternalIdentity"})';

-- ── persons ──────────────────────────────────────────────────────────────────
-- Drop FK constraints referencing persons(id) before renaming the column
ALTER TABLE public.external_identities   DROP CONSTRAINT IF EXISTS external_identities_person_id_fkey;
ALTER TABLE public.group_members         DROP CONSTRAINT IF EXISTS group_members_person_id_fkey;
ALTER TABLE public.onboarding_requests   DROP CONSTRAINT IF EXISTS onboarding_requests_person_id_fkey;

ALTER TABLE public.persons DROP CONSTRAINT IF EXISTS persons_pkey;
ALTER TABLE public.persons RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.persons ADD PRIMARY KEY (_uuid_id);

ALTER TABLE public.persons ADD COLUMN id TEXT
    GENERATED ALWAYS AS (public.encode_global_id('Person', _uuid_id::text)) STORED;

COMMENT ON COLUMN public.persons._uuid_id IS E'@primaryKey\n@omit';

ALTER TABLE public.external_identities
    ADD CONSTRAINT external_identities_person_id_fkey
    FOREIGN KEY (person_id) REFERENCES public.persons(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.group_members
    ADD CONSTRAINT group_members_person_id_fkey
    FOREIGN KEY (person_id) REFERENCES public.persons(_uuid_id) ON DELETE RESTRICT;
COMMENT ON CONSTRAINT group_members_person_id_fkey ON public.group_members
    IS E'@graphql({"foreign_name": "person"})';

ALTER TABLE public.onboarding_requests
    ADD CONSTRAINT onboarding_requests_person_id_fkey
    FOREIGN KEY (person_id) REFERENCES public.persons(_uuid_id) ON DELETE RESTRICT;

-- is_group_member (last defined V20260527000000): p.id -> p._uuid_id
CREATE OR REPLACE FUNCTION public.is_group_member(group_uuid UUID)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (
        SELECT 1
        FROM public.group_members gm
        JOIN public.persons p ON p._uuid_id = gm.person_id
        WHERE gm.group_id = group_uuid
          AND p.auth_user_id = auth.uid()
    );
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

-- has_tenant_permission (last defined V20260527000000): p.id -> p._uuid_id
CREATE OR REPLACE FUNCTION public.has_tenant_permission(tenant TEXT, required_permission TEXT)
RETURNS BOOLEAN AS $$
DECLARE
    permission_rank  INT;
    required_rank    INT;
BEGIN
    SELECT MAX(CASE
        WHEN tap.permission = 'REQUESTER' THEN 1
        WHEN tap.permission = 'VIEWER'    THEN 2
        WHEN tap.permission = 'EDITOR'    THEN 3
        WHEN tap.permission = 'OWNER'     THEN 4
        ELSE 0
    END) INTO permission_rank
    FROM public.tenant_asset_policies tap
    JOIN public.tenant_assets          ta  ON ta.id  = tap.tenant_asset_id
    JOIN public.group_members          gm  ON gm.group_id = tap.group_id
    JOIN public.persons                p   ON p._uuid_id = gm.person_id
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

-- check_tenant_permission_for_user (last defined V20260610000000):
-- p.id -> p._uuid_id. This is the explicit-user RPC used by resolver authorization.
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
    JOIN public.tenant_assets ta ON ta.id = tap.tenant_asset_id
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

-- add_owner_to_group (last defined V20260703000000): v_person_id now holds a value read
-- from/written to persons._uuid_id, so its declared type changes UUID -> UUID (unchanged,
-- since _uuid_id is still UUID) but every persons.id reference becomes persons._uuid_id.
CREATE OR REPLACE FUNCTION public.add_owner_to_group()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public'
AS $function$
DECLARE
    v_person_id UUID;
BEGIN
    SELECT _uuid_id INTO v_person_id FROM public.persons WHERE auth_user_id = NEW.created_by;
    IF v_person_id IS NULL THEN
        INSERT INTO public.persons (auth_user_id) VALUES (NEW.created_by)
        RETURNING _uuid_id INTO v_person_id;
    END IF;

    INSERT INTO public.group_members (group_id, person_id)
    VALUES (NEW._uuid_id, v_person_id)
    ON CONFLICT (group_id, person_id) DO NOTHING;
    RETURN NEW;
END;
$function$;

-- sync_admin_group_membership (last defined V20260703000000): p.id -> p._uuid_id
CREATE OR REPLACE FUNCTION public.sync_admin_group_membership()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'auth'
AS $function$
DECLARE
    group_name TEXT;
    auth_user_id UUID;
    person_id UUID;
BEGIN
    IF TG_OP = 'INSERT' THEN
        SELECT name INTO group_name FROM public.groups WHERE _uuid_id = NEW.group_id;
        person_id := NEW.person_id;
    ELSE
        SELECT name INTO group_name FROM public.groups WHERE _uuid_id = OLD.group_id;
        person_id := OLD.person_id;
    END IF;

    IF group_name = 'Admins' THEN
        SELECT p.auth_user_id INTO auth_user_id
        FROM public.persons p
        WHERE p._uuid_id = person_id;

        IF auth_user_id IS NOT NULL THEN
            UPDATE auth.users
            SET raw_app_meta_data =
                COALESCE(raw_app_meta_data, '{}'::jsonb) ||
                jsonb_build_object('is_admin', TG_OP = 'INSERT')
            WHERE id = auth_user_id;
        END IF;
    END IF;

    RETURN NULL;
END;
$function$;

-- sync_oauth_identity_to_external (last defined V20260602000100): every bare
-- "public.persons ... id" reference below is the person lookup/merge/insert path;
-- v_person_id/v_new_blank_person_id now hold values read from/written to _uuid_id.
CREATE OR REPLACE FUNCTION public.sync_oauth_identity_to_external()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
SET row_security = off
AS $func$
DECLARE
    v_provider TEXT;
    v_external_user_id TEXT;
    v_external_username TEXT;
    v_person_id UUID;
    v_new_blank_person_id UUID;
BEGIN
    v_provider := NEW.provider;

    IF v_provider NOT IN ('github', 'discord') THEN
        RETURN NEW;
    END IF;

    v_external_user_id := COALESCE(
        NEW.identity_data->>'sub',
        NEW.identity_data->>'provider_id'
    );

    IF v_provider = 'github' THEN
        v_external_username := COALESCE(
            NEW.identity_data->>'user_name',
            NEW.identity_data->>'login',
            NEW.identity_data->>'preferred_username',
            NEW.identity_data->>'email'
        );
    ELSIF v_provider = 'discord' THEN
        v_external_username := COALESCE(
            (NEW.identity_data->'custom_claims')->>'global_name',
            NEW.identity_data->>'name',
            NEW.identity_data->>'full_name',
            NEW.identity_data->>'email'
        );
    END IF;

    IF v_external_user_id IS NULL OR v_external_username IS NULL THEN
        RETURN NEW;
    END IF;

    -- Find the blank person auto-created by create_person_for_new_user
    SELECT _uuid_id INTO v_new_blank_person_id
    FROM public.persons
    WHERE auth_user_id = NEW.user_id::uuid
    LIMIT 1;

    -- Find a pre-existing person by external identity (excluding the blank one)
    SELECT ei.person_id INTO v_person_id
    FROM public.external_identities ei
    WHERE ei.provider = v_provider
      AND ei.external_user_id = v_external_user_id
      AND (v_new_blank_person_id IS NULL OR ei.person_id != v_new_blank_person_id)
    LIMIT 1;

    IF v_person_id IS NOT NULL AND v_new_blank_person_id IS NOT NULL AND v_person_id != v_new_blank_person_id THEN
        -- Merge: clear auth_user_id from blank person first (removes unique conflict)
        UPDATE public.persons SET auth_user_id = NULL WHERE _uuid_id = v_new_blank_person_id;
        -- Link pre-existing person to this auth user
        UPDATE public.persons SET auth_user_id = NEW.user_id::uuid WHERE _uuid_id = v_person_id;
        -- Re-parent any group memberships
        UPDATE public.group_members SET person_id = v_person_id WHERE person_id = v_new_blank_person_id;
        -- Delete the blank duplicate
        DELETE FROM public.persons WHERE _uuid_id = v_new_blank_person_id;

    ELSIF v_person_id IS NULL THEN
        v_person_id := v_new_blank_person_id;
    END IF;

    IF v_person_id IS NULL THEN
        RETURN NEW;
    END IF;

    INSERT INTO public.external_identities (
        person_id, provider, external_user_id, external_username, verified_at
    )
    VALUES (v_person_id, v_provider, v_external_user_id, v_external_username, now())
    ON CONFLICT (provider, external_user_id) DO UPDATE SET
        person_id         = EXCLUDED.person_id,
        external_username = EXCLUDED.external_username,
        verified_at       = EXCLUDED.verified_at;

    RETURN NEW;
END;
$func$;

-- onboarding_requests_own policy (V20260604000000): SELECT id -> SELECT _uuid_id
DROP POLICY IF EXISTS "onboarding_requests_own" ON public.onboarding_requests;
CREATE POLICY "onboarding_requests_own" ON public.onboarding_requests
    FOR ALL USING (
        person_id IN (
            SELECT _uuid_id FROM public.persons WHERE auth_user_id = auth.uid()
        )
    );

-- Restate the policies that select the person's internal key so their post-migration
-- definitions explicitly use _uuid_id rather than relying on column-rename propagation.
DROP POLICY IF EXISTS "Editors can remove group members" ON public.group_members;
CREATE POLICY "Editors can remove group members"
    ON public.group_members FOR DELETE
    USING (
        public.is_admin()
        OR public.has_tenant_permission('default', 'EDITOR')
        OR person_id IN (
            SELECT _uuid_id FROM public.persons WHERE auth_user_id = auth.uid()
        )
    );

DROP POLICY IF EXISTS "Users can view own external identities" ON public.external_identities;
CREATE POLICY "Users can view own external identities"
    ON public.external_identities FOR SELECT
    USING (
        person_id IN (
            SELECT _uuid_id FROM public.persons WHERE auth_user_id = auth.uid()
        )
        OR public.is_admin()
        OR public.has_tenant_permission('default', 'EDITOR')
    );

-- ── sync_jobs ────────────────────────────────────────────────────────────────
-- No incoming FKs reference sync_jobs(id), and no function/policy reads sync_jobs.id
-- directly — no drop/re-add or function fixups needed.
ALTER TABLE public.sync_jobs DROP CONSTRAINT IF EXISTS sync_jobs_pkey;
ALTER TABLE public.sync_jobs RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.sync_jobs ADD PRIMARY KEY (_uuid_id);

ALTER TABLE public.sync_jobs ADD COLUMN id TEXT
    GENERATED ALWAYS AS (public.encode_global_id('SyncJob', _uuid_id::text)) STORED;

COMMENT ON COLUMN public.sync_jobs._uuid_id IS E'@primaryKey\n@omit';

-- ── external_identities ───────────────────────────────────────────────────────
-- No incoming FKs reference external_identities(id), and no function/policy reads
-- external_identities.id directly — no drop/re-add or function fixups needed.
ALTER TABLE public.external_identities DROP CONSTRAINT IF EXISTS external_identities_pkey;
ALTER TABLE public.external_identities RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.external_identities ADD PRIMARY KEY (_uuid_id);

ALTER TABLE public.external_identities ADD COLUMN id TEXT
    GENERATED ALWAYS AS (public.encode_global_id('ExternalIdentity', _uuid_id::text)) STORED;

COMMENT ON COLUMN public.external_identities._uuid_id IS E'@primaryKey\n@omit';

-- The generated expressions are non-null whenever their UUID primary keys are non-null.
-- Record that invariant in PostgreSQL metadata so it matches GraphQL's ID! contract and
-- the generated Hibernate model. groups/external_group_accesses were converted earlier.
ALTER TABLE public.groups ALTER COLUMN id SET NOT NULL;
ALTER TABLE public.external_group_accesses ALTER COLUMN id SET NOT NULL;
ALTER TABLE public.persons ALTER COLUMN id SET NOT NULL;
ALTER TABLE public.sync_jobs ALTER COLUMN id SET NOT NULL;
ALTER TABLE public.external_identities ALTER COLUMN id SET NOT NULL;
