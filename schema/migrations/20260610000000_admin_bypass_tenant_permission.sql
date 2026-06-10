-- Admins should be granted OWNER-level access on all tenants implicitly.
-- The previous implementation only checked tenant_asset_policies rows, so
-- even platform admins got EDITOR errors when registering Discord/GitHub.
CREATE OR REPLACE FUNCTION public.check_tenant_permission_for_user(
    p_user_id          UUID,
    p_tenant           TEXT,
    p_required_permission TEXT
)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
STABLE
AS $$
DECLARE
    permission_rank  INT;
    required_rank    INT;
    v_is_admin       BOOLEAN;
BEGIN
    -- Admins bypass all tenant permission checks.
    SELECT COALESCE(
        (raw_app_meta_data ->> 'is_admin')::boolean,
        false
    ) INTO v_is_admin
    FROM auth.users
    WHERE id = p_user_id;

    IF v_is_admin THEN
        RETURN true;
    END IF;

    SELECT CASE
        WHEN tap.permission = 'REQUESTER' THEN 1
        WHEN tap.permission = 'VIEWER'    THEN 2
        WHEN tap.permission = 'EDITOR'    THEN 3
        WHEN tap.permission = 'OWNER'     THEN 4
        ELSE 0
    END INTO permission_rank
    FROM public.tenant_asset_policies tap
    JOIN public.tenant_assets          ta  ON ta.id  = tap.tenant_asset_id
    JOIN public.group_members          gm  ON gm.group_id = tap.group_id
    JOIN public.persons                p   ON p.id   = gm.person_id
    WHERE ta.tenant_name = p_tenant
      AND p.auth_user_id = p_user_id
    ORDER BY permission_rank DESC
    LIMIT 1;

    required_rank := CASE p_required_permission
        WHEN 'REQUESTER' THEN 1
        WHEN 'VIEWER'    THEN 2
        WHEN 'EDITOR'    THEN 3
        WHEN 'OWNER'     THEN 4
        ELSE 99
    END;

    RETURN COALESCE(permission_rank, 0) >= required_rank;
END;
$$;
