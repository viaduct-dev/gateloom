-- Allow a tenant editor to review the group named by an access request.
--
-- Group visibility remains restricted to members, creators, and admins. The
-- additional relation is deliberately limited to pending requests for a
-- tenant on which the current user has EDITOR permission; it does not make
-- every group visible to every tenant editor.

DROP POLICY IF EXISTS "Tenant editors can view groups under review" ON public.groups;

CREATE POLICY "Tenant editors can view groups under review"
    ON public.groups FOR SELECT
    TO authenticated
    USING (
        public.is_group_member(_uuid_id)
        OR public.is_admin()
        OR created_by = auth.uid()
        OR EXISTS (
            SELECT 1
            FROM public.access_requests request
            WHERE request.group_id = public.groups._uuid_id
              AND public.has_tenant_permission(request.tenant_name, 'EDITOR')
        )
    );
