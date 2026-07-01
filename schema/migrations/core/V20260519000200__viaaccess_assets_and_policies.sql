-- ViaAccess: shared parent tables for assets and policies
-- All concrete asset/policy tables FK back to these for referential integrity

-- Shared parent for all asset types
CREATE TABLE IF NOT EXISTS public.assets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_type TEXT NOT NULL
        CHECK (asset_type IN ('GITHUB_REPO', 'GITHUB_TEAM', 'ASANA_PROJECT', 'ASANA_PORTFOLIO')),
    tenant_name TEXT NOT NULL,           -- 'github', 'asana', etc.
    external_id TEXT NOT NULL,           -- provider-specific identifier
    name TEXT NOT NULL,                  -- human-readable label, never used as a key
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    -- prevent duplicate registrations of the same external resource
    UNIQUE (tenant_name, asset_type, external_id)
);

CREATE INDEX IF NOT EXISTS idx_assets_tenant_name ON public.assets(tenant_name);
CREATE INDEX IF NOT EXISTS idx_assets_asset_type  ON public.assets(asset_type);

ALTER TABLE public.assets ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Authenticated users can view assets"
    ON public.assets FOR SELECT
    USING (auth.uid() IS NOT NULL);

CREATE POLICY "Admins can manage assets"
    ON public.assets FOR ALL
    USING (public.is_admin())
    WITH CHECK (public.is_admin());

-- Shared parent for all external-access policy types
-- NOTE: TenantAssetPolicy is governance-only and NOT in this table
CREATE TABLE IF NOT EXISTS public.external_group_accesses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    policy_type TEXT NOT NULL
        CHECK (policy_type IN ('GITHUB_REPO', 'GITHUB_TEAM', 'ASANA_PROJECT', 'ASANA_PORTFOLIO')),
    group_id UUID NOT NULL REFERENCES public.groups(id) ON DELETE CASCADE,
    external_group_id UUID NOT NULL REFERENCES public.assets(id) ON DELETE CASCADE,
    permission TEXT NOT NULL,
    sync_status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (sync_status IN ('HEALTHY', 'PENDING', 'DEGRADED', 'FAILED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    UNIQUE (external_group_id, group_id)
);

CREATE INDEX IF NOT EXISTS idx_external_group_accesses_group_id ON public.external_group_accesses(group_id);
CREATE INDEX IF NOT EXISTS idx_external_group_accesses_external_group_id ON public.external_group_accesses(external_group_id);

ALTER TABLE public.external_group_accesses ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Group members can view policies"
    ON public.external_group_accesses FOR SELECT
    USING (public.is_group_member(group_id) OR public.is_admin());

CREATE POLICY "Admins can manage policies"
    ON public.external_group_accesses FOR ALL
    USING (public.is_admin())
    WITH CHECK (public.is_admin());
