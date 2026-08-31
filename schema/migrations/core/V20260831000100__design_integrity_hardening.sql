-- Schema-backed integrity hardening for the existing GraphQL model.
--
-- This migration intentionally contains only constraints, indexes, and RLS
-- policies attached to modeled tables. Cross-row workflows stay in the
-- application layer; this migration does not create hidden RPCs or triggers.

-- A Group.createdBy value is part of the GraphQL contract. The preceding data
-- migration repairs legacy NULL values before this constraint is installed.
ALTER TABLE public.groups
    ALTER COLUMN created_by SET NOT NULL;

ALTER TABLE public.groups DROP CONSTRAINT IF EXISTS groups_owner_id_fkey;
ALTER TABLE public.groups DROP CONSTRAINT IF EXISTS groups_created_by_fkey;
ALTER TABLE public.groups
    ADD CONSTRAINT groups_created_by_fkey
    FOREIGN KEY (created_by) REFERENCES auth.users(id) ON DELETE RESTRICT;

DROP POLICY IF EXISTS "Tenant editors can create groups" ON public.groups;
CREATE POLICY "Tenant editors can create groups"
    ON public.groups FOR INSERT
    WITH CHECK (
        auth.uid() IS NOT NULL
        AND created_by = auth.uid()
        AND (
            public.is_admin()
            OR public.has_tenant_permission('default', 'EDITOR')
        )
    );

-- One parent access row represents one group/external-group relationship.
-- Refuse an ambiguous production state instead of silently deleting data.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM public.external_group_accesses
        GROUP BY external_group_id, group_id
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION
            'Cannot add external grant uniqueness: duplicate external_group_id/group_id rows exist';
    END IF;
END;
$$;

CREATE UNIQUE INDEX IF NOT EXISTS external_group_accesses_external_group_group_key
    ON public.external_group_accesses (external_group_id, group_id);

-- Preserve request history while resolving legacy duplicate pending requests.
-- The oldest request remains actionable; later requests are terminalized before
-- the schema-level uniqueness constraint is installed.
WITH ranked_pending AS (
    SELECT
        _uuid_id,
        ROW_NUMBER() OVER (
            PARTITION BY external_group_id, group_id
            ORDER BY requested_at, _uuid_id
        ) AS request_rank
    FROM public.access_requests
    WHERE status = 'PENDING'
)
UPDATE public.access_requests request
   SET status = 'CANCELED',
       reviewed_at = COALESCE(request.reviewed_at, now()),
       reviewer_note = CASE
           WHEN request.reviewer_note IS NULL THEN
               'Canceled during migration: an older pending request already exists.'
           ELSE request.reviewer_note ||
               ' Canceled during migration: an older pending request already exists.'
       END
  FROM ranked_pending duplicate
 WHERE request._uuid_id = duplicate._uuid_id
   AND duplicate.request_rank > 1;

CREATE UNIQUE INDEX IF NOT EXISTS access_requests_one_pending_group_asset
    ON public.access_requests (external_group_id, group_id)
    WHERE status = 'PENDING';

-- PostgreSQL RLS does not inherit from a parent table. Keep provider subtype
-- metadata aligned with the visibility of its modeled external-group parent.
DROP POLICY IF EXISTS "Authenticated users can view discord org groups"
    ON public.discord_org_groups;
CREATE POLICY "Tenant viewers can view discord org groups"
    ON public.discord_org_groups FOR SELECT TO authenticated
    USING (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = discord_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'VIEWER')
        )
    );

DROP POLICY IF EXISTS "Authenticated users can view google org groups"
    ON public.google_org_groups;
CREATE POLICY "Tenant viewers can view google org groups"
    ON public.google_org_groups FOR SELECT TO authenticated
    USING (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = google_org_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'VIEWER')
        )
    );

DROP POLICY IF EXISTS "Authenticated users can view discord server role groups"
    ON public.discord_server_role_groups;
CREATE POLICY "Tenant viewers can view discord server role groups"
    ON public.discord_server_role_groups FOR SELECT TO authenticated
    USING (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = discord_server_role_groups.id
              AND public.has_tenant_permission(eg.tenant_name, 'VIEWER')
        )
    );

-- Tenant editors may create provider membership rows for a group they manage;
-- the parent relationship remains the source of authorization. The policy is
-- expressed inline so no authorization helper function becomes an API surface.
DROP POLICY IF EXISTS "Group members can view discord org memberships"
    ON public.discord_org_memberships;
CREATE POLICY "Authorized users can view discord org memberships"
    ON public.discord_org_memberships FOR SELECT TO authenticated
    USING (
        public.is_group_member(group_id)
        OR public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = discord_org_memberships.external_group_id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );
CREATE POLICY "Tenant editors can insert discord org memberships"
    ON public.discord_org_memberships FOR INSERT TO authenticated
    WITH CHECK (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = discord_org_memberships.external_group_id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );

DROP POLICY IF EXISTS "Group members can view google org memberships"
    ON public.google_org_memberships;
CREATE POLICY "Authorized users can view google org memberships"
    ON public.google_org_memberships FOR SELECT TO authenticated
    USING (
        public.is_group_member(group_id)
        OR public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = google_org_memberships.external_group_id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );
CREATE POLICY "Tenant editors can insert google org memberships"
    ON public.google_org_memberships FOR INSERT TO authenticated
    WITH CHECK (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = google_org_memberships.external_group_id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );

DROP POLICY IF EXISTS "Group members can view discord server role memberships"
    ON public.discord_server_role_memberships;
CREATE POLICY "Authorized users can view discord server role memberships"
    ON public.discord_server_role_memberships FOR SELECT TO authenticated
    USING (
        public.is_group_member(group_id)
        OR public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = discord_server_role_memberships.external_group_id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );
CREATE POLICY "Tenant editors can insert discord server role memberships"
    ON public.discord_server_role_memberships FOR INSERT TO authenticated
    WITH CHECK (
        public.is_admin()
        OR EXISTS (
            SELECT 1
            FROM public.external_groups eg
            WHERE eg._uuid_id = discord_server_role_memberships.external_group_id
              AND public.has_tenant_permission(eg.tenant_name, 'EDITOR')
        )
    );
