-- Discord role policies: link a Gateloom group to a Discord role within a server.
-- The sync executor assigns/removes that role for every member of the group.

CREATE TABLE IF NOT EXISTS public.discord_role_policies (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    external_group_id UUID NOT NULL REFERENCES public.external_groups(id) ON DELETE CASCADE,
    group_id UUID NOT NULL REFERENCES public.groups(id) ON DELETE CASCADE,
    role_id TEXT NOT NULL,
    role_name TEXT NOT NULL,
    sync_status TEXT NOT NULL DEFAULT 'PENDING' CHECK (sync_status IN ('HEALTHY','PENDING','DEGRADED','FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (external_group_id, group_id, role_id)
);

CREATE INDEX IF NOT EXISTS idx_discord_role_policies_external_group_id ON public.discord_role_policies(external_group_id);
CREATE INDEX IF NOT EXISTS idx_discord_role_policies_group_id ON public.discord_role_policies(group_id);

ALTER TABLE public.discord_role_policies ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Group members can view discord role policies"
    ON public.discord_role_policies FOR SELECT
    USING (public.is_group_member(group_id) OR public.is_admin());

CREATE POLICY "Admins can manage discord role policies"
    ON public.discord_role_policies FOR ALL
    USING (public.is_admin()) WITH CHECK (public.is_admin());
