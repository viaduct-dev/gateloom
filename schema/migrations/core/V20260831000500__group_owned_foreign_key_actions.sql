-- Group ownership is represented by foreign-key actions, not an application
-- cleanup procedure. A single DELETE of a group therefore removes its owned
-- grants, memberships, governance links, and access requests atomically.
-- Import history remains independent: import_requests.result_group_id is
-- nullable and already uses ON DELETE SET NULL.

ALTER TABLE public.access_requests
    DROP CONSTRAINT IF EXISTS access_requests_group_id_fkey;
ALTER TABLE public.access_requests
    ADD CONSTRAINT access_requests_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.asana_project_memberships
    DROP CONSTRAINT IF EXISTS asana_project_policies_group_id_fkey;
ALTER TABLE public.asana_project_memberships
    ADD CONSTRAINT asana_project_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.discord_org_memberships
    DROP CONSTRAINT IF EXISTS discord_org_memberships_group_id_fkey;
ALTER TABLE public.discord_org_memberships
    ADD CONSTRAINT discord_org_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.github_org_memberships
    DROP CONSTRAINT IF EXISTS github_org_memberships_group_id_fkey;
ALTER TABLE public.github_org_memberships
    ADD CONSTRAINT github_org_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.github_team_memberships
    DROP CONSTRAINT IF EXISTS github_team_policies_group_id_fkey;
ALTER TABLE public.github_team_memberships
    ADD CONSTRAINT github_team_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.google_org_memberships
    DROP CONSTRAINT IF EXISTS google_org_memberships_group_id_fkey;
ALTER TABLE public.google_org_memberships
    ADD CONSTRAINT google_org_memberships_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.tenant_asset_policies
    DROP CONSTRAINT IF EXISTS tenant_asset_policies_group_id_fkey;
ALTER TABLE public.tenant_asset_policies
    ADD CONSTRAINT tenant_asset_policies_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;

ALTER TABLE public.external_group_accesses
    DROP CONSTRAINT IF EXISTS external_group_accesses_group_id_fkey;
ALTER TABLE public.external_group_accesses
    ADD CONSTRAINT external_group_accesses_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(_uuid_id) ON DELETE CASCADE;
