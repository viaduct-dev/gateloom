-- Complete the GraphQL-authored local relationship model.
--
-- ExternalGroup is a subtree Node, so its database-facing id must use the same
-- generated GlobalID shape as Group, Person, SyncJob, and ExternalIdentity.
-- Preserve every provider-table reference to the UUID primary key while doing
-- the conversion. Also restore the sync_jobs FK that was accidentally dropped
-- when assets were renamed to external_groups.

DO $migration_preflight$
BEGIN
    IF to_regprocedure('public.encode_global_id(text,text)') IS NULL THEN
        RAISE EXCEPTION 'Expected public.encode_global_id(text,text)';
    END IF;
    IF NOT EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.external_groups'::regclass
          AND attname = 'id'
          AND atttypid = 'uuid'::regtype
          AND NOT attisdropped
    ) OR EXISTS (
        SELECT 1
        FROM pg_attribute
        WHERE attrelid = 'public.external_groups'::regclass
          AND attname = '_uuid_id'
          AND NOT attisdropped
    ) THEN
        RAISE EXCEPTION 'public.external_groups is not in the expected pre-conversion shape';
    END IF;
END
$migration_preflight$;

ALTER TABLE public.external_group_accesses         DROP CONSTRAINT external_group_accesses_external_group_id_fkey;
ALTER TABLE public.github_team_groups              DROP CONSTRAINT github_team_assets_id_fkey;
ALTER TABLE public.github_team_memberships         DROP CONSTRAINT github_team_memberships_external_group_id_fkey;
ALTER TABLE public.asana_project_groups            DROP CONSTRAINT asana_project_assets_id_fkey;
ALTER TABLE public.asana_project_memberships       DROP CONSTRAINT asana_project_memberships_external_group_id_fkey;
ALTER TABLE public.access_requests                 DROP CONSTRAINT access_requests_external_group_id_fkey;
ALTER TABLE public.github_org_groups               DROP CONSTRAINT github_org_groups_id_fkey;
ALTER TABLE public.discord_org_groups              DROP CONSTRAINT discord_org_groups_id_fkey;
ALTER TABLE public.discord_org_memberships         DROP CONSTRAINT discord_org_memberships_external_group_id_fkey;
ALTER TABLE public.google_org_groups               DROP CONSTRAINT google_org_groups_id_fkey;
ALTER TABLE public.google_org_memberships          DROP CONSTRAINT google_org_memberships_external_group_id_fkey;
ALTER TABLE public.github_org_memberships          DROP CONSTRAINT github_org_memberships_external_group_id_fkey;
ALTER TABLE public.discord_server_role_groups      DROP CONSTRAINT discord_server_role_groups_id_fkey;
ALTER TABLE public.discord_server_role_groups      DROP CONSTRAINT discord_server_role_groups_server_id_fkey;
ALTER TABLE public.discord_server_role_memberships DROP CONSTRAINT discord_server_role_memberships_external_group_id_fkey;

ALTER TABLE public.external_groups DROP CONSTRAINT assets_pkey;
ALTER TABLE public.external_groups RENAME COLUMN id TO _uuid_id;
ALTER TABLE public.external_groups ADD PRIMARY KEY (_uuid_id);
ALTER TABLE public.external_groups ADD COLUMN id TEXT
    GENERATED ALWAYS AS (
        public.encode_global_id('ExternalGroup', _uuid_id::text)
    ) STORED NOT NULL;
COMMENT ON COLUMN public.external_groups._uuid_id IS E'@primaryKey\n@omit';

COMMENT ON TABLE public.access_requests IS E'@graphql({"name": "AccessRequest"})';
COMMENT ON TABLE public.external_group_accesses IS E'@graphql({"name": "ExternalGroupAccess"})';
COMMENT ON TABLE public.external_groups IS E'@graphql({"name": "ExternalGroup"})';
COMMENT ON TABLE public.external_identities IS E'@graphql({"name": "ExternalIdentity"})';
COMMENT ON TABLE public.groups IS E'@graphql({"name": "Group"})';
COMMENT ON TABLE public.group_members IS E'@graphql({"name": "GroupMember"})';
COMMENT ON TABLE public.import_requests IS E'@graphql({"name": "ImportRequest"})';
COMMENT ON TABLE public.onboarding_requests IS E'@graphql({"name": "OnboardingRequest"})';
COMMENT ON TABLE public.persons IS E'@graphql({"name": "Person"})';
COMMENT ON TABLE public.sync_jobs IS E'@graphql({"name": "SyncJob"})';
COMMENT ON TABLE public.tenant_assets IS E'@graphql({"name": "TenantAsset"})';
COMMENT ON TABLE public.tenant_asset_policies IS E'@graphql({"name": "TenantAssetPolicy"})';

ALTER TABLE public.external_group_accesses
    ADD CONSTRAINT external_group_accesses_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.github_team_groups
    ADD CONSTRAINT github_team_assets_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.github_team_memberships
    ADD CONSTRAINT github_team_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.asana_project_groups
    ADD CONSTRAINT asana_project_assets_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.asana_project_memberships
    ADD CONSTRAINT asana_project_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.access_requests
    ADD CONSTRAINT access_requests_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.github_org_groups
    ADD CONSTRAINT github_org_groups_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.discord_org_groups
    ADD CONSTRAINT discord_org_groups_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.discord_org_memberships
    ADD CONSTRAINT discord_org_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.google_org_groups
    ADD CONSTRAINT google_org_groups_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.google_org_memberships
    ADD CONSTRAINT google_org_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.github_org_memberships
    ADD CONSTRAINT github_org_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;
ALTER TABLE public.discord_server_role_groups
    ADD CONSTRAINT discord_server_role_groups_id_fkey
    FOREIGN KEY (id) REFERENCES public.external_groups(_uuid_id) ON DELETE CASCADE;
ALTER TABLE public.discord_server_role_groups
    ADD CONSTRAINT discord_server_role_groups_server_id_fkey
    FOREIGN KEY (server_id) REFERENCES public.external_groups(_uuid_id) ON DELETE CASCADE;
ALTER TABLE public.discord_server_role_memberships
    ADD CONSTRAINT discord_server_role_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.sync_jobs
    ADD CONSTRAINT sync_jobs_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(_uuid_id) ON DELETE RESTRICT;

CREATE OR REPLACE FUNCTION public.check_external_group_type(
    group_id UUID,
    expected_type TEXT
)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (
        SELECT 1
        FROM public.external_groups
        WHERE _uuid_id = group_id
          AND group_type = expected_type
    );
END;
$$ LANGUAGE plpgsql STABLE;

CREATE OR REPLACE FUNCTION public.check_membership_group_type(
    external_group_id UUID,
    expected_type TEXT
)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (
        SELECT 1
        FROM public.external_groups
        WHERE _uuid_id = external_group_id
          AND group_type = expected_type
    );
END;
$$ LANGUAGE plpgsql STABLE;

COMMENT ON CONSTRAINT access_requests_external_group_id_fkey ON public.access_requests
    IS E'@graphql({"foreign_name": "externalGroup"})';
COMMENT ON CONSTRAINT access_requests_group_id_fkey ON public.access_requests
    IS E'@graphql({"foreign_name": "group"})';
COMMENT ON CONSTRAINT external_group_accesses_external_group_id_fkey ON public.external_group_accesses
    IS E'@graphql({"foreign_name": "externalGroup"})';
COMMENT ON CONSTRAINT external_group_accesses_group_id_fkey ON public.external_group_accesses
    IS E'@graphql({"foreign_name": "group", "local_name": "externalAccesses"})';
COMMENT ON CONSTRAINT external_identities_person_id_fkey ON public.external_identities
    IS E'@graphql({"foreign_name": "person"})';
COMMENT ON CONSTRAINT group_members_group_id_fkey ON public.group_members
    IS E'@graphql({"local_name": "members"})';
COMMENT ON CONSTRAINT group_members_person_id_fkey ON public.group_members
    IS E'@graphql({"foreign_name": "person"})';
COMMENT ON CONSTRAINT import_requests_result_group_id_fkey ON public.import_requests
    IS E'@graphql({"foreign_name": "resultGroup"})';
COMMENT ON CONSTRAINT onboarding_requests_person_id_fkey ON public.onboarding_requests
    IS E'@graphql({"foreign_name": "person"})';
COMMENT ON CONSTRAINT sync_jobs_external_group_id_fkey ON public.sync_jobs
    IS E'@graphql({"foreign_name": "externalGroup"})';
COMMENT ON CONSTRAINT tenant_asset_policies_group_id_fkey ON public.tenant_asset_policies
    IS E'@graphql({"foreign_name": "group"})';
COMMENT ON CONSTRAINT tenant_asset_policies_tenant_asset_id_fkey ON public.tenant_asset_policies
    IS E'@graphql({"foreign_name": "tenantAsset", "local_name": "policies"})';
