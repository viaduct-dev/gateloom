-- Encode Viaduct GlobalIDs directly into the database for Node types served by the subtree.
--
-- Viaduct GlobalIDs are Base64("TypeName:localId"). By storing them in the id column
-- that PostGraphile exposes, SubtreeClient no longer needs to re-encode UUIDs after
-- fetching from PostGraphile — the subtree returns already-encoded IDs.
--
-- Only Group and ExternalGroupAccess implement the Node interface and require encoded IDs.
-- GroupMember.id is a plain ID scalar (not a Node GlobalID), so it stays as-is.
--
-- Strategy for each table:
--   1. Rename id (UUID PK) → _uuid_id
--   2. Re-create the primary key on _uuid_id
--   3. Add a GENERATED ALWAYS AS TEXT column named id containing the encoded GlobalID
--   4. Add PostGraphile smart comments: @primaryKey on _uuid_id (so PostGraphile uses it
--      for node resolution) and @omit (so it's hidden from the GraphQL schema)
--   5. For groups: drop and re-add all FK constraints that referenced groups(id)

-- Helper: base64-encode the Viaduct GlobalID format without newlines.
-- encode(convert_to('TypeName:uuid', 'UTF8'), 'base64') produces standard base64 but
-- PostgreSQL inserts newlines every 76 chars. chr(10) removes them.
--
-- Wrapped in an IMMUTABLE SQL function because a GENERATED ALWAYS AS (...) STORED
-- expression requires every function it calls to be IMMUTABLE, and convert_to() is
-- only declared STABLE in Postgres's catalog (its result depends on the connection's
-- encoding in general, though not for the ASCII-only "TypeName:" prefix + UUID text
-- used here). Postgres trusts the declared volatility rather than inspecting the body,
-- so this is the standard, safe way to use it in a generated column.
CREATE OR REPLACE FUNCTION public.encode_global_id(type_name TEXT, local_id TEXT)
RETURNS TEXT
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT replace(encode(convert_to(type_name || ':' || local_id, 'UTF8'), 'base64'), chr(10), '')
$$;

-- ── groups ────────────────────────────────────────────────────────────────────

-- Drop all FK constraints referencing groups(id) before renaming the column
ALTER TABLE public.group_members                   DROP CONSTRAINT IF EXISTS group_members_group_id_fkey;
ALTER TABLE public.access_requests                 DROP CONSTRAINT IF EXISTS access_requests_group_id_fkey;
ALTER TABLE public.asana_project_memberships       DROP CONSTRAINT IF EXISTS asana_project_policies_group_id_fkey;
ALTER TABLE public.discord_org_memberships         DROP CONSTRAINT IF EXISTS discord_org_memberships_group_id_fkey;
ALTER TABLE public.github_org_memberships          DROP CONSTRAINT IF EXISTS github_org_memberships_group_id_fkey;
ALTER TABLE public.github_team_memberships         DROP CONSTRAINT IF EXISTS github_team_policies_group_id_fkey;
ALTER TABLE public.google_org_memberships          DROP CONSTRAINT IF EXISTS google_org_memberships_group_id_fkey;
ALTER TABLE public.tenant_asset_policies           DROP CONSTRAINT IF EXISTS tenant_asset_policies_group_id_fkey;
ALTER TABLE public.discord_server_role_memberships DROP CONSTRAINT IF EXISTS discord_server_role_memberships_group_id_fkey;
ALTER TABLE public.import_requests                 DROP CONSTRAINT IF EXISTS import_requests_result_group_id_fkey;
-- external_group_accesses.group_id also references groups(id)
ALTER TABLE public.external_group_accesses         DROP CONSTRAINT IF EXISTS external_group_accesses_group_id_fkey;
-- NOTE: discord_role_policies was dropped entirely by V20260619000000 (replaced by
-- discord_server_role_groups/discord_server_role_memberships) — no drop needed here.

-- Rename the PK column and update the primary key
ALTER TABLE public.groups DROP CONSTRAINT IF EXISTS groups_pkey;
ALTER TABLE public.groups RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.groups ADD PRIMARY KEY (_uuid_id);

-- Add the encoded GlobalID column
ALTER TABLE public.groups ADD COLUMN id TEXT
    GENERATED ALWAYS AS (public.encode_global_id('Group', _uuid_id::text)) STORED;

-- Tell PostGraphile: _uuid_id is the primary key for node resolution; hide it from GraphQL schema
COMMENT ON COLUMN public.groups._uuid_id IS E'@primaryKey\n@omit';

-- add_owner_to_group (from V20260527000000) inserted group_members.group_id using NEW.id,
-- which was the UUID PK before this migration. Now that groups.id is the encoded-GlobalID TEXT
-- column, it must use NEW._uuid_id instead — group_members.group_id is still UUID.
CREATE OR REPLACE FUNCTION public.add_owner_to_group()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public'
AS $function$
DECLARE
    v_person_id UUID;
BEGIN
    SELECT id INTO v_person_id FROM public.persons WHERE auth_user_id = NEW.created_by;
    IF v_person_id IS NULL THEN
        INSERT INTO public.persons (auth_user_id) VALUES (NEW.created_by)
        RETURNING id INTO v_person_id;
    END IF;

    INSERT INTO public.group_members (group_id, person_id)
    VALUES (NEW._uuid_id, v_person_id)
    ON CONFLICT (group_id, person_id) DO NOTHING;
    RETURN NEW;
END;
$function$;

-- sync_admin_group_membership (from V20260629000000) looked up groups by `WHERE id =
-- NEW.group_id` / `OLD.group_id`, comparing group_members.group_id (UUID) against
-- groups.id — now the encoded-GlobalID TEXT column. Must compare against _uuid_id instead.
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
        WHERE p.id = person_id;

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

-- check_membership_type (from V20260529000200) still queried `FROM public.policies`, the
-- table's name before V20260701001000 renamed it to external_group_accesses, and compared
-- `id = membership_id` — now the encoded-GlobalID TEXT column vs. a UUID parameter. This
-- function backs a live CHECK constraint on discord_org_memberships/google_org_memberships
-- (V20260602000000), so it must be fixed for any insert into those tables to keep working.
CREATE OR REPLACE FUNCTION public.check_membership_type(membership_id uuid, expected_type text)
RETURNS boolean
LANGUAGE plpgsql
STABLE
AS $function$
BEGIN
    RETURN EXISTS (
        SELECT 1 FROM public.external_group_accesses
        WHERE _uuid_id = membership_id AND policy_type = expected_type
    );
END;
$function$;

-- Re-add all FK constraints pointing to the new _uuid_id column
ALTER TABLE public.group_members
    ADD CONSTRAINT group_members_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.access_requests
    ADD CONSTRAINT access_requests_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.asana_project_memberships
    ADD CONSTRAINT asana_project_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.discord_org_memberships
    ADD CONSTRAINT discord_org_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.github_org_memberships
    ADD CONSTRAINT github_org_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.github_team_memberships
    ADD CONSTRAINT github_team_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.google_org_memberships
    ADD CONSTRAINT google_org_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.tenant_asset_policies
    ADD CONSTRAINT tenant_asset_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.discord_server_role_memberships
    ADD CONSTRAINT discord_server_role_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

-- import_requests.result_group_id is nullable (SET NULL on delete) — re-add inline
ALTER TABLE public.import_requests
    ADD CONSTRAINT import_requests_result_group_id_fkey
    FOREIGN KEY (result_group_id) REFERENCES public.groups(_uuid_id) ON DELETE SET NULL;

-- external_group_accesses.group_id was RESTRICT (changed in V20260604000200)
ALTER TABLE public.external_group_accesses
    ADD CONSTRAINT external_group_accesses_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE RESTRICT;
-- Restore PostGraphile smart comment from V20260702000000
COMMENT ON CONSTRAINT external_group_accesses_group_id_fkey ON public.external_group_accesses
    IS E'@foreignFieldName externalAccesses\n@fieldName group';

-- ── external_group_accesses ───────────────────────────────────────────────────
-- Six membership tables share their id with external_group_accesses.id (each membership
-- row's id is also a FK back to its policy row, from when this table was named `policies`)
-- — same drop/rename/re-add treatment as groups above.

ALTER TABLE public.discord_server_role_memberships DROP CONSTRAINT IF EXISTS discord_server_role_memberships_id_fkey;
ALTER TABLE public.discord_org_memberships         DROP CONSTRAINT IF EXISTS discord_org_memberships_id_fkey;
ALTER TABLE public.github_org_memberships          DROP CONSTRAINT IF EXISTS github_org_memberships_id_fkey;
ALTER TABLE public.github_team_memberships         DROP CONSTRAINT IF EXISTS github_team_policies_id_fkey;
ALTER TABLE public.google_org_memberships          DROP CONSTRAINT IF EXISTS google_org_memberships_id_fkey;
ALTER TABLE public.asana_project_memberships       DROP CONSTRAINT IF EXISTS asana_project_policies_id_fkey;

-- The original PK constraint kept its pre-rename name (policies_pkey) — Postgres does not
-- rename constraints when a table is renamed.
ALTER TABLE public.external_group_accesses DROP CONSTRAINT IF EXISTS policies_pkey;
ALTER TABLE public.external_group_accesses RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.external_group_accesses ADD PRIMARY KEY (_uuid_id);

ALTER TABLE public.external_group_accesses ADD COLUMN id TEXT
    GENERATED ALWAYS AS (public.encode_global_id('ExternalGroupAccess', _uuid_id::text)) STORED;

COMMENT ON COLUMN public.external_group_accesses._uuid_id IS E'@primaryKey\n@omit';

-- Re-add all FK constraints pointing to the new _uuid_id column
ALTER TABLE public.discord_server_role_memberships
    ADD CONSTRAINT discord_server_role_memberships_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_group_accesses(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.discord_org_memberships
    ADD CONSTRAINT discord_org_memberships_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_group_accesses(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.github_org_memberships
    ADD CONSTRAINT github_org_memberships_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_group_accesses(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.github_team_memberships
    ADD CONSTRAINT github_team_policies_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_group_accesses(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.google_org_memberships
    ADD CONSTRAINT google_org_memberships_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_group_accesses(_uuid_id) ON DELETE RESTRICT;

ALTER TABLE public.asana_project_memberships
    ADD CONSTRAINT asana_project_policies_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_group_accesses(_uuid_id) ON DELETE RESTRICT;
