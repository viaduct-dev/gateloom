-- Add DISCORD_ORG and GOOGLE_ORG group types

ALTER TABLE public.external_groups
    DROP CONSTRAINT IF EXISTS external_groups_group_type_check;
ALTER TABLE public.external_groups
    ADD CONSTRAINT external_groups_group_type_check
    CHECK (group_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG', 'GOOGLE_ORG'));

-- Update shared external group access type check too
ALTER TABLE public.external_group_accesses
    DROP CONSTRAINT IF EXISTS external_group_accesses_policy_type_check;
ALTER TABLE public.external_group_accesses
    ADD CONSTRAINT external_group_accesses_policy_type_check
    CHECK (policy_type IN ('GITHUB_TEAM', 'ASANA_PROJECT', 'DISCORD_ORG', 'GOOGLE_ORG'));

-- Recreate check_external_group_type to allow new types
CREATE OR REPLACE FUNCTION public.check_external_group_type(group_id UUID, expected_type TEXT)
RETURNS BOOLEAN AS $$
BEGIN
    RETURN EXISTS (SELECT 1 FROM public.external_groups WHERE id = group_id AND group_type = expected_type);
END;
$$ LANGUAGE plpgsql STABLE;

-- Discord server groups
CREATE TABLE IF NOT EXISTS public.discord_org_groups (
    id UUID PRIMARY KEY REFERENCES public.external_groups(id) ON DELETE CASCADE,
    guild_id TEXT NOT NULL,
    guild_name TEXT NOT NULL
);
ALTER TABLE public.discord_org_groups ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Authenticated users can view discord org groups"
    ON public.discord_org_groups FOR SELECT USING (auth.uid() IS NOT NULL);
CREATE POLICY "Admins can manage discord org groups"
    ON public.discord_org_groups FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Discord memberships
CREATE TABLE IF NOT EXISTS public.discord_org_memberships (
    id UUID PRIMARY KEY REFERENCES public.external_group_accesses(id) ON DELETE CASCADE,
    external_group_id UUID NOT NULL REFERENCES public.external_groups(id) ON DELETE CASCADE,
    group_id UUID NOT NULL REFERENCES public.groups(id) ON DELETE CASCADE,
    permission TEXT NOT NULL DEFAULT 'MEMBER' CHECK (permission IN ('MEMBER')),
    sync_status TEXT NOT NULL DEFAULT 'PENDING' CHECK (sync_status IN ('HEALTHY','PENDING','DEGRADED','FAILED')),
    UNIQUE (external_group_id, group_id)
);
CREATE INDEX IF NOT EXISTS idx_discord_org_memberships_external_group_id ON public.discord_org_memberships(external_group_id);
CREATE INDEX IF NOT EXISTS idx_discord_org_memberships_group_id ON public.discord_org_memberships(group_id);
ALTER TABLE public.discord_org_memberships ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Group members can view discord org memberships"
    ON public.discord_org_memberships FOR SELECT USING (public.is_group_member(group_id) OR public.is_admin());
CREATE POLICY "Admins can manage discord org memberships"
    ON public.discord_org_memberships FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Google Workspace org groups
CREATE TABLE IF NOT EXISTS public.google_org_groups (
    id UUID PRIMARY KEY REFERENCES public.external_groups(id) ON DELETE CASCADE,
    domain TEXT NOT NULL
);
ALTER TABLE public.google_org_groups ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Authenticated users can view google org groups"
    ON public.google_org_groups FOR SELECT USING (auth.uid() IS NOT NULL);
CREATE POLICY "Admins can manage google org groups"
    ON public.google_org_groups FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Google memberships
CREATE TABLE IF NOT EXISTS public.google_org_memberships (
    id UUID PRIMARY KEY REFERENCES public.external_group_accesses(id) ON DELETE CASCADE,
    external_group_id UUID NOT NULL REFERENCES public.external_groups(id) ON DELETE CASCADE,
    group_id UUID NOT NULL REFERENCES public.groups(id) ON DELETE CASCADE,
    permission TEXT NOT NULL DEFAULT 'MEMBER' CHECK (permission IN ('MEMBER')),
    sync_status TEXT NOT NULL DEFAULT 'PENDING' CHECK (sync_status IN ('HEALTHY','PENDING','DEGRADED','FAILED')),
    UNIQUE (external_group_id, group_id)
);
CREATE INDEX IF NOT EXISTS idx_google_org_memberships_external_group_id ON public.google_org_memberships(external_group_id);
CREATE INDEX IF NOT EXISTS idx_google_org_memberships_group_id ON public.google_org_memberships(group_id);
ALTER TABLE public.google_org_memberships ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Group members can view google org memberships"
    ON public.google_org_memberships FOR SELECT USING (public.is_group_member(group_id) OR public.is_admin());
CREATE POLICY "Admins can manage google org memberships"
    ON public.google_org_memberships FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- Cross-type constraints for new tables
ALTER TABLE public.discord_org_groups ADD CONSTRAINT discord_org_groups_type_check
    CHECK (public.check_external_group_type(id, 'DISCORD_ORG'));
ALTER TABLE public.google_org_groups ADD CONSTRAINT google_org_groups_type_check
    CHECK (public.check_external_group_type(id, 'GOOGLE_ORG'));
ALTER TABLE public.discord_org_memberships ADD CONSTRAINT discord_org_memberships_type_check
    CHECK (public.check_membership_type(id, 'DISCORD_ORG'));
ALTER TABLE public.google_org_memberships ADD CONSTRAINT google_org_memberships_type_check
    CHECK (public.check_membership_type(id, 'GOOGLE_ORG'));

-- Fix sync_jobs group_type constraint to include new provider types
ALTER TABLE public.sync_jobs
    DROP CONSTRAINT IF EXISTS sync_jobs_asset_type_check;
ALTER TABLE public.sync_jobs
    DROP CONSTRAINT IF EXISTS sync_jobs_group_type_check;
ALTER TABLE public.sync_jobs
    ADD CONSTRAINT sync_jobs_group_type_check
    CHECK (group_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG', 'GOOGLE_ORG'));
