-- Import requests: a PENDING review before a GitHub team import executes.
-- Submitting an import request captures the intent (team slug, desired group name).
-- An EDITOR approves it, which triggers the actual RegisterGitHubTeam + CreateGroup
-- + ImportGitHubTeam work. Rejected requests record why.

CREATE TABLE IF NOT EXISTS public.import_requests (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_name      TEXT NOT NULL DEFAULT 'github',
    team_slug        TEXT NOT NULL,
    team_name        TEXT NOT NULL,
    org              TEXT NOT NULL,
    group_name       TEXT NOT NULL,
    status           TEXT NOT NULL DEFAULT 'PENDING'
                         CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    requested_by     UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    reviewed_by      UUID REFERENCES auth.users(id) ON DELETE SET NULL,
    requested_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    reviewed_at      TIMESTAMP WITH TIME ZONE,
    reviewer_note    TEXT,
    -- populated after successful approval
    result_group_id          UUID REFERENCES public.groups(id) ON DELETE SET NULL,
    result_imported          INT,
    result_already_member    INT
);

CREATE INDEX IF NOT EXISTS idx_import_requests_tenant    ON public.import_requests(tenant_name);
CREATE INDEX IF NOT EXISTS idx_import_requests_status    ON public.import_requests(status);
CREATE INDEX IF NOT EXISTS idx_import_requests_requested ON public.import_requests(requested_by);

ALTER TABLE public.import_requests ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Editors can create import requests"
    ON public.import_requests FOR INSERT
    WITH CHECK (
        auth.uid() IS NOT NULL
        AND requested_by = auth.uid()
        AND public.has_tenant_permission(tenant_name, 'EDITOR')
    );

CREATE POLICY "Editors can view import requests for their tenants"
    ON public.import_requests FOR SELECT
    USING (
        public.is_admin()
        OR public.has_tenant_permission(tenant_name, 'EDITOR')
    );

CREATE POLICY "Editors can update import requests"
    ON public.import_requests FOR UPDATE
    USING (
        public.is_admin()
        OR public.has_tenant_permission(tenant_name, 'EDITOR')
    )
    WITH CHECK (
        public.is_admin()
        OR public.has_tenant_permission(tenant_name, 'EDITOR')
    );
