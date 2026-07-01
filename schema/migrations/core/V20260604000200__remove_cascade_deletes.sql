-- Replace all ON DELETE CASCADE foreign keys with ON DELETE RESTRICT.
-- Cascade deletes caused production data loss when test auth users were cleaned up.
-- Nothing should be silently deleted as a side effect of deleting something else.

-- access_requests
ALTER TABLE public.access_requests DROP CONSTRAINT IF EXISTS access_requests_external_group_id_fkey;
ALTER TABLE public.access_requests ADD CONSTRAINT access_requests_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;
ALTER TABLE public.access_requests DROP CONSTRAINT IF EXISTS access_requests_group_id_fkey;
ALTER TABLE public.access_requests ADD CONSTRAINT access_requests_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;

-- asana_project_groups
ALTER TABLE public.asana_project_groups DROP CONSTRAINT IF EXISTS asana_project_assets_id_fkey;
ALTER TABLE public.asana_project_groups ADD CONSTRAINT asana_project_assets_id_fkey FOREIGN KEY (id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;

-- asana_project_memberships
ALTER TABLE public.asana_project_memberships DROP CONSTRAINT IF EXISTS asana_project_memberships_external_group_id_fkey;
ALTER TABLE public.asana_project_memberships ADD CONSTRAINT asana_project_memberships_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;
ALTER TABLE public.asana_project_memberships DROP CONSTRAINT IF EXISTS asana_project_policies_group_id_fkey;
ALTER TABLE public.asana_project_memberships ADD CONSTRAINT asana_project_policies_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.asana_project_memberships DROP CONSTRAINT IF EXISTS asana_project_policies_id_fkey;
ALTER TABLE public.asana_project_memberships ADD CONSTRAINT asana_project_policies_id_fkey FOREIGN KEY (id) REFERENCES public.external_group_accesses(id) ON DELETE RESTRICT;

-- discord_org_groups
ALTER TABLE public.discord_org_groups DROP CONSTRAINT IF EXISTS discord_org_groups_id_fkey;
ALTER TABLE public.discord_org_groups ADD CONSTRAINT discord_org_groups_id_fkey FOREIGN KEY (id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;

-- discord_org_memberships
ALTER TABLE public.discord_org_memberships DROP CONSTRAINT IF EXISTS discord_org_memberships_external_group_id_fkey;
ALTER TABLE public.discord_org_memberships ADD CONSTRAINT discord_org_memberships_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;
ALTER TABLE public.discord_org_memberships DROP CONSTRAINT IF EXISTS discord_org_memberships_group_id_fkey;
ALTER TABLE public.discord_org_memberships ADD CONSTRAINT discord_org_memberships_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.discord_org_memberships DROP CONSTRAINT IF EXISTS discord_org_memberships_id_fkey;
ALTER TABLE public.discord_org_memberships ADD CONSTRAINT discord_org_memberships_id_fkey FOREIGN KEY (id) REFERENCES public.external_group_accesses(id) ON DELETE RESTRICT;

-- external_identities
ALTER TABLE public.external_identities DROP CONSTRAINT IF EXISTS external_identities_person_id_fkey;
ALTER TABLE public.external_identities ADD CONSTRAINT external_identities_person_id_fkey FOREIGN KEY (person_id) REFERENCES public.persons(id) ON DELETE RESTRICT;

-- github_org_groups
ALTER TABLE public.github_org_groups DROP CONSTRAINT IF EXISTS github_org_groups_id_fkey;
ALTER TABLE public.github_org_groups ADD CONSTRAINT github_org_groups_id_fkey FOREIGN KEY (id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;

-- github_org_memberships (created in 20260603000000)
ALTER TABLE public.github_org_memberships DROP CONSTRAINT IF EXISTS github_org_memberships_external_group_id_fkey;
ALTER TABLE public.github_org_memberships ADD CONSTRAINT github_org_memberships_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;
ALTER TABLE public.github_org_memberships DROP CONSTRAINT IF EXISTS github_org_memberships_group_id_fkey;
ALTER TABLE public.github_org_memberships ADD CONSTRAINT github_org_memberships_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.github_org_memberships DROP CONSTRAINT IF EXISTS github_org_memberships_id_fkey;
ALTER TABLE public.github_org_memberships ADD CONSTRAINT github_org_memberships_id_fkey FOREIGN KEY (id) REFERENCES public.external_group_accesses(id) ON DELETE RESTRICT;

-- github_team_groups
ALTER TABLE public.github_team_groups DROP CONSTRAINT IF EXISTS github_team_assets_id_fkey;
ALTER TABLE public.github_team_groups ADD CONSTRAINT github_team_assets_id_fkey FOREIGN KEY (id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;

-- github_team_memberships
ALTER TABLE public.github_team_memberships DROP CONSTRAINT IF EXISTS github_team_memberships_external_group_id_fkey;
ALTER TABLE public.github_team_memberships ADD CONSTRAINT github_team_memberships_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;
ALTER TABLE public.github_team_memberships DROP CONSTRAINT IF EXISTS github_team_policies_group_id_fkey;
ALTER TABLE public.github_team_memberships ADD CONSTRAINT github_team_policies_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.github_team_memberships DROP CONSTRAINT IF EXISTS github_team_policies_id_fkey;
ALTER TABLE public.github_team_memberships ADD CONSTRAINT github_team_policies_id_fkey FOREIGN KEY (id) REFERENCES public.external_group_accesses(id) ON DELETE RESTRICT;

-- google_org_groups
ALTER TABLE public.google_org_groups DROP CONSTRAINT IF EXISTS google_org_groups_id_fkey;
ALTER TABLE public.google_org_groups ADD CONSTRAINT google_org_groups_id_fkey FOREIGN KEY (id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;

-- google_org_memberships
ALTER TABLE public.google_org_memberships DROP CONSTRAINT IF EXISTS google_org_memberships_external_group_id_fkey;
ALTER TABLE public.google_org_memberships ADD CONSTRAINT google_org_memberships_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;
ALTER TABLE public.google_org_memberships DROP CONSTRAINT IF EXISTS google_org_memberships_group_id_fkey;
ALTER TABLE public.google_org_memberships ADD CONSTRAINT google_org_memberships_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.google_org_memberships DROP CONSTRAINT IF EXISTS google_org_memberships_id_fkey;
ALTER TABLE public.google_org_memberships ADD CONSTRAINT google_org_memberships_id_fkey FOREIGN KEY (id) REFERENCES public.external_group_accesses(id) ON DELETE RESTRICT;

-- group_members
ALTER TABLE public.group_members DROP CONSTRAINT IF EXISTS group_members_group_id_fkey;
ALTER TABLE public.group_members ADD CONSTRAINT group_members_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.group_members DROP CONSTRAINT IF EXISTS group_members_person_id_fkey;
ALTER TABLE public.group_members ADD CONSTRAINT group_members_person_id_fkey FOREIGN KEY (person_id) REFERENCES public.persons(id) ON DELETE RESTRICT;

-- groups
ALTER TABLE public.groups DROP CONSTRAINT IF EXISTS groups_owner_id_fkey;
ALTER TABLE public.groups ADD CONSTRAINT groups_owner_id_fkey FOREIGN KEY (created_by) REFERENCES auth.users(id) ON DELETE SET NULL;

-- onboarding_requests
ALTER TABLE public.onboarding_requests DROP CONSTRAINT IF EXISTS onboarding_requests_person_id_fkey;
ALTER TABLE public.onboarding_requests ADD CONSTRAINT onboarding_requests_person_id_fkey FOREIGN KEY (person_id) REFERENCES public.persons(id) ON DELETE RESTRICT;

-- external_group_accesses
ALTER TABLE public.external_group_accesses DROP CONSTRAINT IF EXISTS external_group_accesses_group_id_fkey;
ALTER TABLE public.external_group_accesses ADD CONSTRAINT external_group_accesses_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.external_group_accesses DROP CONSTRAINT IF EXISTS external_group_accesses_external_group_id_fkey;
ALTER TABLE public.external_group_accesses ADD CONSTRAINT external_group_accesses_external_group_id_fkey FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT;

-- tenant_asset_policies
ALTER TABLE public.tenant_asset_policies DROP CONSTRAINT IF EXISTS tenant_asset_policies_group_id_fkey;
ALTER TABLE public.tenant_asset_policies ADD CONSTRAINT tenant_asset_policies_group_id_fkey FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE RESTRICT;
ALTER TABLE public.tenant_asset_policies DROP CONSTRAINT IF EXISTS tenant_asset_policies_tenant_asset_id_fkey;
ALTER TABLE public.tenant_asset_policies ADD CONSTRAINT tenant_asset_policies_tenant_asset_id_fkey FOREIGN KEY (tenant_asset_id) REFERENCES public.tenant_assets(id) ON DELETE RESTRICT;
