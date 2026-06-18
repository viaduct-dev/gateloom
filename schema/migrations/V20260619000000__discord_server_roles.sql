-- Replace discord_role_policies with discord_server_roles: each Discord role
-- becomes a first-class external group with standard memberships.

DROP TABLE IF EXISTS public.discord_role_policies;

-- Add DISCORD_SERVER_ROLE to the allowed group_type values
ALTER TABLE public.external_groups DROP CONSTRAINT IF EXISTS external_groups_group_type_check;
ALTER TABLE public.external_groups ADD CONSTRAINT external_groups_group_type_check
    CHECK (group_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG', 'GOOGLE_ORG', 'DISCORD_SERVER_ROLE'));

CREATE TABLE IF NOT EXISTS public.discord_server_role_groups (
    id UUID PRIMARY KEY REFERENCES public.external_groups(id) ON DELETE CASCADE,
    server_id UUID NOT NULL REFERENCES public.external_groups(id) ON DELETE CASCADE,
    role_id TEXT NOT NULL,
    role_name TEXT NOT NULL,
    UNIQUE (server_id, role_id)
);
ALTER TABLE public.discord_server_role_groups ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Authenticated users can view discord server role groups"
    ON public.discord_server_role_groups FOR SELECT USING (auth.uid() IS NOT NULL);
CREATE POLICY "Admins can manage discord server role groups"
    ON public.discord_server_role_groups FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE TABLE IF NOT EXISTS public.discord_server_role_memberships (
    id UUID PRIMARY KEY REFERENCES public.policies(id) ON DELETE CASCADE,
    external_group_id UUID NOT NULL REFERENCES public.external_groups(id) ON DELETE CASCADE,
    group_id UUID NOT NULL REFERENCES public.groups(id) ON DELETE CASCADE,
    permission TEXT NOT NULL DEFAULT 'MEMBER' CHECK (permission IN ('MEMBER')),
    sync_status TEXT NOT NULL DEFAULT 'PENDING' CHECK (sync_status IN ('HEALTHY','PENDING','DEGRADED','FAILED')),
    UNIQUE (external_group_id, group_id)
);
CREATE INDEX IF NOT EXISTS idx_discord_server_role_memberships_external_group_id
    ON public.discord_server_role_memberships(external_group_id);
CREATE INDEX IF NOT EXISTS idx_discord_server_role_memberships_group_id
    ON public.discord_server_role_memberships(group_id);
ALTER TABLE public.discord_server_role_memberships ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Group members can view discord server role memberships"
    ON public.discord_server_role_memberships FOR SELECT
    USING (public.is_group_member(group_id) OR public.is_admin());
CREATE POLICY "Admins can manage discord server role memberships"
    ON public.discord_server_role_memberships FOR ALL
    USING (public.is_admin()) WITH CHECK (public.is_admin());
