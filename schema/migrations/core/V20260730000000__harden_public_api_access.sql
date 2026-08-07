-- Close public API access paths that bypass application authorization.

-- github_org_groups is a concrete subtype of external_groups. PostgreSQL RLS
-- does not inherit from the parent table, so protect the subtype explicitly.
ALTER TABLE public.github_org_groups ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "GitHub tenant viewers can view github org groups"
    ON public.github_org_groups;
DROP POLICY IF EXISTS "GitHub tenant editors can insert github org groups"
    ON public.github_org_groups;
DROP POLICY IF EXISTS "GitHub tenant editors can update github org groups"
    ON public.github_org_groups;
DROP POLICY IF EXISTS "GitHub tenant editors can delete github org groups"
    ON public.github_org_groups;

CREATE POLICY "GitHub tenant viewers can view github org groups"
    ON public.github_org_groups
    FOR SELECT
    TO authenticated
    USING (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg.id = github_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'VIEWER')
        )
    );

CREATE POLICY "GitHub tenant editors can insert github org groups"
    ON public.github_org_groups
    FOR INSERT
    TO authenticated
    WITH CHECK (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg.id = github_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );

CREATE POLICY "GitHub tenant editors can update github org groups"
    ON public.github_org_groups
    FOR UPDATE
    TO authenticated
    USING (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg.id = github_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    )
    WITH CHECK (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg.id = github_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );

CREATE POLICY "GitHub tenant editors can delete github org groups"
    ON public.github_org_groups
    FOR DELETE
    TO authenticated
    USING (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg.id = github_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );

-- Replace the public read policy and the id=id worker bypass. Background jobs
-- use service_role, which bypasses RLS; interactive writes require an editor.
ALTER TABLE public.github_org_memberships ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "github_org_memberships_select"
    ON public.github_org_memberships;
DROP POLICY IF EXISTS "github_org_memberships_all"
    ON public.github_org_memberships;

CREATE POLICY "Authorized users can view github org memberships"
    ON public.github_org_memberships
    FOR SELECT
    TO authenticated
    USING (
        public.is_admin()
        OR public.is_group_member(group_id)
        OR public.has_tenant_permission('github', 'EDITOR')
    );

CREATE POLICY "GitHub tenant editors can insert github org memberships"
    ON public.github_org_memberships
    FOR INSERT
    TO authenticated
    WITH CHECK (
        public.is_admin()
        OR public.has_tenant_permission('github', 'EDITOR')
    );

CREATE POLICY "GitHub tenant editors can update github org memberships"
    ON public.github_org_memberships
    FOR UPDATE
    TO authenticated
    USING (
        public.is_admin()
        OR public.has_tenant_permission('github', 'EDITOR')
    )
    WITH CHECK (
        public.is_admin()
        OR public.has_tenant_permission('github', 'EDITOR')
    );

CREATE POLICY "GitHub tenant editors can delete github org memberships"
    ON public.github_org_memberships
    FOR DELETE
    TO authenticated
    USING (
        public.is_admin()
        OR public.has_tenant_permission('github', 'EDITOR')
    );

-- search_users reads auth.users as its owner. Require a real authenticated
-- session in both the function body and its EXECUTE privileges.
CREATE OR REPLACE FUNCTION public.search_users(search_query TEXT)
RETURNS TABLE (
    id UUID,
    email TEXT,
    raw_app_meta_data JSONB,
    created_at TIMESTAMPTZ
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = pg_catalog, auth, pg_temp
AS $$
BEGIN
    IF auth.uid() IS NULL THEN
        RAISE EXCEPTION 'Authentication required'
            USING ERRCODE = 'insufficient_privilege';
    END IF;

    RETURN QUERY
    SELECT
        u.id,
        u.email::TEXT,
        u.raw_app_meta_data,
        u.created_at
    FROM auth.users u
    WHERE u.email ILIKE '%' || search_query || '%'
    ORDER BY u.email
    LIMIT 10;
END;
$$;

REVOKE ALL ON FUNCTION public.search_users(TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.search_users(TEXT) TO authenticated, service_role;

-- These privileged RPCs perform their own admin checks, but should not be
-- discoverable or executable by anonymous clients.
REVOKE ALL ON FUNCTION public.set_user_admin(UUID, BOOLEAN) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.get_all_users() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.delete_user_by_id(UUID) FROM PUBLIC, anon;

GRANT EXECUTE ON FUNCTION public.set_user_admin(UUID, BOOLEAN)
    TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.get_all_users()
    TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.delete_user_by_id(UUID)
    TO authenticated, service_role;

-- The backend permission check accepts an explicit user ID and must not be an
-- anonymous authorization oracle.
REVOKE ALL ON FUNCTION public.check_tenant_permission_for_user(UUID, TEXT, TEXT)
    FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.check_tenant_permission_for_user(UUID, TEXT, TEXT)
    TO authenticated, service_role;

-- This obsolete test helper is SECURITY DEFINER and deletes shared data.
DROP FUNCTION IF EXISTS public.cleanup_test_data();
