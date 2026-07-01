-- Fix constraint functions that still reference the old "assets" table name.
-- After the rename migration, "assets" is now "external_groups" and "asset_type" is "group_type".
-- Drop the stale constraints and recreate the helper functions with the new names.

-- ============================================================
-- 1. Drop stale constraints that call the old functions
-- ============================================================

ALTER TABLE public.github_team_groups
    DROP CONSTRAINT IF EXISTS github_team_assets_type_check;

ALTER TABLE public.asana_project_groups
    DROP CONSTRAINT IF EXISTS asana_project_assets_type_check;

ALTER TABLE public.github_team_memberships
    DROP CONSTRAINT IF EXISTS github_team_policies_type_check;

ALTER TABLE public.asana_project_memberships
    DROP CONSTRAINT IF EXISTS asana_project_policies_type_check;

ALTER TABLE public.github_team_memberships
    DROP CONSTRAINT IF EXISTS github_team_policies_asset_type_check;

ALTER TABLE public.asana_project_memberships
    DROP CONSTRAINT IF EXISTS asana_project_policies_asset_type_check;

-- Also drop org groups constraint if it exists
ALTER TABLE public.github_org_groups
    DROP CONSTRAINT IF EXISTS github_org_groups_type_check;

-- ============================================================
-- 2. Drop the stale functions
-- ============================================================

DROP FUNCTION IF EXISTS public.check_asset_type(UUID, TEXT);
DROP FUNCTION IF EXISTS public.check_policy_type(UUID, TEXT);
DROP FUNCTION IF EXISTS public.check_policy_asset_type(UUID, TEXT);

-- ============================================================
-- 3. Recreate functions with new table/column names
-- ============================================================

CREATE OR REPLACE FUNCTION public.check_external_group_type(group_id UUID, expected_type TEXT)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (
        SELECT 1 FROM public.external_groups
        WHERE id = group_id AND group_type = expected_type
    );
END;
$$ LANGUAGE plpgsql STABLE;

CREATE OR REPLACE FUNCTION public.check_membership_type(membership_id UUID, expected_type TEXT)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (
        SELECT 1 FROM public.external_group_accesses
        WHERE id = membership_id AND policy_type = expected_type
    );
END;
$$ LANGUAGE plpgsql STABLE;

CREATE OR REPLACE FUNCTION public.check_membership_group_type(external_group_id UUID, expected_type TEXT)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (
        SELECT 1 FROM public.external_groups
        WHERE id = external_group_id AND group_type = expected_type
    );
END;
$$ LANGUAGE plpgsql STABLE;

-- ============================================================
-- 4. Re-add constraints using the new functions
-- ============================================================

ALTER TABLE public.github_team_groups
    ADD CONSTRAINT github_team_groups_type_check
    CHECK (public.check_external_group_type(id, 'GITHUB_TEAM'));

ALTER TABLE public.asana_project_groups
    ADD CONSTRAINT asana_project_groups_type_check
    CHECK (public.check_external_group_type(id, 'ASANA_PROJECT'));

ALTER TABLE public.github_org_groups
    ADD CONSTRAINT github_org_groups_type_check
    CHECK (public.check_external_group_type(id, 'GITHUB_ORG'));

ALTER TABLE public.github_team_memberships
    ADD CONSTRAINT github_team_memberships_type_check
    CHECK (public.check_membership_type(id, 'GITHUB_TEAM'));

ALTER TABLE public.asana_project_memberships
    ADD CONSTRAINT asana_project_memberships_type_check
    CHECK (public.check_membership_type(id, 'ASANA_PROJECT'));

ALTER TABLE public.github_team_memberships
    ADD CONSTRAINT github_team_memberships_group_type_check
    CHECK (public.check_membership_group_type(external_group_id, 'GITHUB_TEAM'));

ALTER TABLE public.asana_project_memberships
    ADD CONSTRAINT asana_project_memberships_group_type_check
    CHECK (public.check_membership_group_type(external_group_id, 'ASANA_PROJECT'));
