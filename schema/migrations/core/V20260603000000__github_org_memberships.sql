-- Add github_org_memberships table for linking ViaAccess groups to GitHub orgs.

CREATE TABLE IF NOT EXISTS public.github_org_memberships (
    id UUID PRIMARY KEY REFERENCES public.external_group_accesses(id) ON DELETE CASCADE,
    external_group_id UUID NOT NULL REFERENCES public.external_groups(id) ON DELETE CASCADE,
    group_id UUID NOT NULL REFERENCES public.groups(id) ON DELETE CASCADE,
    permission TEXT NOT NULL
        CHECK (permission IN ('MEMBER', 'MAINTAINER')),
    sync_status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (sync_status IN ('HEALTHY', 'PENDING', 'DEGRADED', 'FAILED')),
    UNIQUE (external_group_id, group_id)
);

CREATE INDEX IF NOT EXISTS idx_github_org_memberships_external_group_id
    ON public.github_org_memberships(external_group_id);
CREATE INDEX IF NOT EXISTS idx_github_org_memberships_group_id
    ON public.github_org_memberships(group_id);

ALTER TABLE public.github_org_memberships ENABLE ROW LEVEL SECURITY;

CREATE POLICY "github_org_memberships_select" ON public.github_org_memberships
    FOR SELECT USING (true);

CREATE POLICY "github_org_memberships_all" ON public.github_org_memberships
    FOR ALL USING (
        EXISTS (
            SELECT 1 FROM public.tenant_asset_policies tap
            JOIN public.tenant_assets ta ON ta.id = tap.tenant_asset_id
            JOIN public.group_members gm ON gm.group_id = tap.group_id
            JOIN public.persons p ON p.id = gm.person_id
            WHERE ta.tenant_name = 'github'
              AND tap.permission IN ('EDITOR', 'ADMIN')
              AND p.auth_user_id = auth.uid()
        )
        OR EXISTS (
            SELECT 1 FROM public.sync_jobs WHERE id = id
        )
    );

-- Update shared external group access type check to include GITHUB_ORG
ALTER TABLE public.external_group_accesses
    DROP CONSTRAINT IF EXISTS external_group_accesses_policy_type_check;

ALTER TABLE public.external_group_accesses
    ADD CONSTRAINT external_group_accesses_policy_type_check
    CHECK (policy_type IN (
        'GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT',
        'DISCORD_ORG', 'GOOGLE_ORG'
    ));
