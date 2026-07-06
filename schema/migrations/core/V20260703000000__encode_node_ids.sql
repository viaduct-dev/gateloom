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

-- Helper: base64-encode the Viaduct GlobalID format without newlines
-- encode(convert_to('TypeName:uuid', 'UTF8'), 'base64') produces standard base64 but
-- PostgreSQL inserts newlines every 76 chars. chr(10) removes them.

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
ALTER TABLE public.discord_role_policies           DROP CONSTRAINT IF EXISTS discord_role_policies_group_id_fkey;
ALTER TABLE public.discord_server_role_memberships DROP CONSTRAINT IF EXISTS discord_server_role_memberships_group_id_fkey;
-- external_group_accesses.group_id also references groups(id)
ALTER TABLE public.external_group_accesses         DROP CONSTRAINT IF EXISTS external_group_accesses_group_id_fkey;

-- Rename the PK column and update the primary key
ALTER TABLE public.groups DROP CONSTRAINT IF EXISTS groups_pkey;
ALTER TABLE public.groups RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.groups ADD PRIMARY KEY (_uuid_id);

-- Add the encoded GlobalID column
ALTER TABLE public.groups ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        replace(encode(convert_to('Group:' || _uuid_id::text, 'UTF8'), 'base64'), chr(10), '')
    ) STORED;

-- Tell PostGraphile: _uuid_id is the primary key for node resolution; hide it from GraphQL schema
COMMENT ON COLUMN public.groups._uuid_id IS E'@primaryKey\n@omit';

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

ALTER TABLE public.discord_role_policies
    ADD CONSTRAINT discord_role_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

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
-- No inbound FK references — simple rename + generated column

ALTER TABLE public.external_group_accesses DROP CONSTRAINT IF EXISTS external_group_accesses_pkey;
ALTER TABLE public.external_group_accesses RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.external_group_accesses ADD PRIMARY KEY (_uuid_id);

ALTER TABLE public.external_group_accesses ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        replace(encode(convert_to('ExternalGroupAccess:' || _uuid_id::text, 'UTF8'), 'base64'), chr(10), '')
    ) STORED;

COMMENT ON COLUMN public.external_group_accesses._uuid_id IS E'@primaryKey\n@omit';
