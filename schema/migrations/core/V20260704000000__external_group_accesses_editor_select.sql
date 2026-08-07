-- Tenant editors can INSERT external_group_accesses rows for groups they aren't a member
-- of (grantGroupAccess only requires tenant EDITOR permission, not group membership), but
-- until now they had no matching SELECT policy. PostgREST's `Prefer: return=representation`
-- requires the inserted row to also satisfy a SELECT policy, so those inserts failed with a
-- spurious RLS error even though the INSERT policy correctly allowed the write.

CREATE POLICY "Tenant editors can view policies"
    ON public.external_group_accesses FOR SELECT
    USING (public.has_tenant_permission(public.policy_type_to_tenant(policy_type), 'EDITOR'));
