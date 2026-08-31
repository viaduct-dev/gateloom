-- The shared parent row is now the source of truth for provider membership
-- state.  Sync workers update it first, so tenant editors need an UPDATE
-- policy in addition to the existing INSERT/SELECT/DELETE policies.

DROP POLICY IF EXISTS "Tenant editors can update policies"
    ON public.external_group_accesses;

CREATE POLICY "Tenant editors can update policies"
    ON public.external_group_accesses FOR UPDATE
    USING (
        public.is_admin()
        OR public.has_tenant_permission(
            public.policy_type_to_tenant(policy_type),
            'EDITOR'
        )
    )
    WITH CHECK (
        public.is_admin()
        OR public.has_tenant_permission(
            public.policy_type_to_tenant(policy_type),
            'EDITOR'
        )
    );
