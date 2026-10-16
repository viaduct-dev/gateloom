-- Keep Workspace connections and Google Group targets distinct in the Google tenant.
INSERT INTO public.tenant_assets(tenant_name) VALUES ('google') ON CONFLICT (tenant_name) DO NOTHING;

-- The shared grant RLS helper predates Google Group resources.
CREATE OR REPLACE FUNCTION public.policy_type_to_tenant(policy_type TEXT)
RETURNS TEXT LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
  RETURN CASE
    WHEN policy_type IN ('GITHUB_REPO', 'GITHUB_TEAM') THEN 'github'
    WHEN policy_type IN ('ASANA_PROJECT', 'ASANA_PORTFOLIO') THEN 'asana'
    WHEN policy_type = 'GOOGLE_GROUP' THEN 'google'
    ELSE NULL
  END;
END;
$$;

ALTER TABLE public.external_groups DROP CONSTRAINT external_groups_group_type_check;
ALTER TABLE public.external_groups ADD CONSTRAINT external_groups_group_type_check
  CHECK (group_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG',
                       'DISCORD_SERVER_ROLE', 'GOOGLE_ORG', 'GOOGLE_GROUP'));
ALTER TABLE public.external_group_accesses DROP CONSTRAINT policies_policy_type_check;
ALTER TABLE public.external_group_accesses ADD CONSTRAINT policies_policy_type_check
  CHECK (policy_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG',
                        'DISCORD_SERVER_ROLE', 'GOOGLE_ORG', 'GOOGLE_GROUP'));
ALTER TABLE public.sync_jobs DROP CONSTRAINT sync_jobs_group_type_check;
ALTER TABLE public.sync_jobs ADD CONSTRAINT sync_jobs_group_type_check
  CHECK (group_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG',
                       'DISCORD_SERVER_ROLE', 'GOOGLE_ORG', 'GOOGLE_GROUP'));

-- Reuse the Google provider subtype tables and their existing membership RLS.
ALTER TABLE public.google_org_groups
  ADD COLUMN IF NOT EXISTS provider_group_id TEXT,
  ADD COLUMN IF NOT EXISTS email TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS google_groups_domain_provider_id_key
  ON public.google_org_groups(domain, provider_group_id) WHERE provider_group_id IS NOT NULL;
ALTER TABLE public.google_org_groups DROP CONSTRAINT google_org_groups_type_check;
ALTER TABLE public.google_org_groups ADD CONSTRAINT google_org_groups_type_check CHECK (
  (public.check_external_group_type(id, 'GOOGLE_ORG') AND provider_group_id IS NULL AND email IS NULL)
  OR (public.check_external_group_type(id, 'GOOGLE_GROUP')
      AND provider_group_id IS NOT NULL AND email IS NOT NULL)
);
ALTER TABLE public.google_org_memberships DROP CONSTRAINT google_org_memberships_type_check;
ALTER TABLE public.google_org_memberships ADD CONSTRAINT google_org_memberships_type_check CHECK (
  public.check_membership_type(id, 'GOOGLE_ORG') OR public.check_membership_type(id, 'GOOGLE_GROUP')
);

DROP POLICY IF EXISTS "Google tenant editors can register google groups" ON public.google_org_groups;
CREATE POLICY "Google tenant editors can register google groups"
  ON public.google_org_groups FOR INSERT TO authenticated WITH CHECK (
    EXISTS (SELECT 1 FROM public.external_groups eg
            WHERE eg._uuid_id = google_org_groups.id AND eg.group_type = 'GOOGLE_GROUP'
              AND eg.tenant_name = 'google'
              AND (public.is_admin() OR public.has_tenant_permission('google', 'EDITOR')))
  );

DROP POLICY IF EXISTS "Google tenant editors can remove google group mappings" ON public.google_org_memberships;
CREATE POLICY "Google tenant editors can remove google group mappings"
  ON public.google_org_memberships FOR DELETE TO authenticated USING (
    EXISTS (SELECT 1 FROM public.external_groups eg
            WHERE eg._uuid_id = google_org_memberships.external_group_id
              AND eg.group_type = 'GOOGLE_GROUP' AND eg.tenant_name = 'google'
              AND (public.is_admin() OR public.has_tenant_permission('google', 'EDITOR')))
  );

-- Keep shared parent and provider subtype rows atomic, including concurrent registrations.
CREATE OR REPLACE FUNCTION public.register_google_group(p_domain TEXT, p_provider_group_id TEXT, p_email TEXT, p_name TEXT)
RETURNS UUID LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE asset_id UUID;
BEGIN
  IF NOT (public.is_admin() OR public.has_tenant_permission('google', 'EDITOR')
          OR current_user IN ('postgres', 'service_role')) THEN
    RAISE EXCEPTION 'Google tenant EDITOR permission required' USING ERRCODE = '42501';
  END IF;
  PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(p_domain || '/' || p_provider_group_id, 0));
  SELECT id INTO asset_id FROM public.google_org_groups
    WHERE domain = p_domain AND provider_group_id = p_provider_group_id;
  IF FOUND THEN RETURN asset_id; END IF;
  INSERT INTO public.external_groups(group_type, tenant_name, external_id, name)
    VALUES ('GOOGLE_GROUP', 'google', p_domain || '/' || p_provider_group_id, p_name)
    RETURNING _uuid_id INTO asset_id;
  INSERT INTO public.google_org_groups(id, domain, provider_group_id, email)
    VALUES (asset_id, p_domain, p_provider_group_id, p_email);
  RETURN asset_id;
END;
$$;
REVOKE ALL ON FUNCTION public.register_google_group(TEXT, TEXT, TEXT, TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.register_google_group(TEXT, TEXT, TEXT, TEXT) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.create_google_group_membership(p_external_group_id UUID, p_group_id UUID)
RETURNS UUID LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE membership_id UUID;
BEGIN
  IF NOT (public.is_admin() OR public.has_tenant_permission('google', 'EDITOR')
          OR current_user IN ('postgres', 'service_role')) THEN
    RAISE EXCEPTION 'Google tenant EDITOR permission required' USING ERRCODE = '42501';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.external_groups
                 WHERE _uuid_id = p_external_group_id AND group_type = 'GOOGLE_GROUP' AND tenant_name = 'google') THEN
    RAISE EXCEPTION 'Google Group not found';
  END IF;
  PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(p_external_group_id::TEXT || '/' || p_group_id::TEXT, 0));
  SELECT id INTO membership_id FROM public.google_org_memberships
    WHERE external_group_id = p_external_group_id AND group_id = p_group_id;
  IF NOT FOUND THEN
    INSERT INTO public.external_group_accesses(policy_type, group_id, external_group_id, permission, sync_status)
      VALUES ('GOOGLE_GROUP', p_group_id, p_external_group_id, 'MEMBER', 'PENDING')
      RETURNING _uuid_id INTO membership_id;
    INSERT INTO public.google_org_memberships(id, external_group_id, group_id, permission)
      VALUES (membership_id, p_external_group_id, p_group_id, 'MEMBER');
  END IF;
  INSERT INTO public.sync_jobs(external_group_id, group_type, tenant_name, action)
    VALUES (p_external_group_id, 'GOOGLE_GROUP', 'google', 'RECONCILE_ASSET') ON CONFLICT DO NOTHING;
  RETURN membership_id;
END;
$$;
REVOKE ALL ON FUNCTION public.create_google_group_membership(UUID, UUID) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.create_google_group_membership(UUID, UUID) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.delete_google_group_membership(p_membership_id UUID)
RETURNS BOOLEAN LANGUAGE plpgsql SECURITY INVOKER SET search_path = '' AS $$
DECLARE asset_id UUID; internal_group_id UUID;
BEGIN
  IF NOT (public.is_admin() OR public.has_tenant_permission('google', 'EDITOR')
          OR current_user IN ('postgres', 'service_role')) THEN
    RAISE EXCEPTION 'Google tenant EDITOR permission required' USING ERRCODE = '42501';
  END IF;
  SELECT m.external_group_id, m.group_id INTO asset_id, internal_group_id
    FROM public.google_org_memberships m JOIN public.external_groups eg ON eg._uuid_id = m.external_group_id
    WHERE m.id = p_membership_id AND eg.group_type = 'GOOGLE_GROUP' AND eg.tenant_name = 'google';
  IF NOT FOUND THEN RETURN TRUE; END IF;
  PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(asset_id::TEXT || '/' || internal_group_id::TEXT, 0));
  DELETE FROM public.google_org_memberships WHERE id = p_membership_id;
  DELETE FROM public.external_group_accesses WHERE _uuid_id = p_membership_id;
  INSERT INTO public.sync_jobs(external_group_id, group_type, tenant_name, action)
    VALUES (asset_id, 'GOOGLE_GROUP', 'google', 'RECONCILE_ASSET') ON CONFLICT DO NOTHING;
  RETURN TRUE;
END;
$$;
REVOKE ALL ON FUNCTION public.delete_google_group_membership(UUID) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.delete_google_group_membership(UUID) TO authenticated, service_role;
