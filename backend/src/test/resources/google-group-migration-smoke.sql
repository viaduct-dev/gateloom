-- Run from any directory with psql -X -f this-file.sql against local Supabase.
-- Every schema/fixture change is rolled back, including failures (connection close).
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '3s';
SELECT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public'
               AND table_name = 'google_org_groups' AND column_name = 'provider_group_id') AS google_group_schema_installed \gset
\if :google_group_schema_installed
\else
  \ir ../../../../schema/migrations/core/V20261012000000__google_group_membership_sync.sql
\endif

DO $$
DECLARE
  asset UUID;
  internal_group UUID;
  creator UUID;
  mapping UUID;
BEGIN
  SELECT id INTO creator FROM auth.users LIMIT 1;
  IF creator IS NULL THEN RAISE EXCEPTION 'Create a local test auth user before running this smoke test'; END IF;
  INSERT INTO public.groups(name, created_by) VALUES ('Google migration smoke test', creator)
    RETURNING _uuid_id INTO internal_group;
  asset := public.register_google_group('example.com', 'gateloom-migration-smoke', 'engineering@example.com', 'Docs "Engineering"');
  IF public.register_google_group('example.com', 'gateloom-migration-smoke', 'engineering@example.com', 'Docs "Engineering"') <> asset THEN
    RAISE EXCEPTION 'Registration was not idempotent';
  END IF;
  mapping := public.create_google_group_membership(asset, internal_group);
  IF public.create_google_group_membership(asset, internal_group) <> mapping THEN
    RAISE EXCEPTION 'Mapping creation was not idempotent';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.google_org_memberships WHERE id = mapping AND permission = 'MEMBER') THEN
    RAISE EXCEPTION 'Provider mapping missing';
  END IF;
  BEGIN
    PERFORM public.register_google_group('example.com', 'gateloom-invalid-smoke', NULL, 'Invalid target');
    RAISE EXCEPTION 'Invalid provider metadata was accepted';
  EXCEPTION WHEN check_violation THEN
    IF EXISTS (SELECT 1 FROM public.external_groups WHERE external_id = 'example.com/gateloom-invalid-smoke') THEN
      RAISE EXCEPTION 'Failed registration left an orphan parent';
    END IF;
  END;
  PERFORM public.delete_google_group_membership(mapping);
  IF EXISTS (SELECT 1 FROM public.google_org_memberships WHERE id = mapping) THEN
    RAISE EXCEPTION 'Removing the mapping did not remove the provider subtype';
  END IF;
  IF EXISTS (SELECT 1 FROM public.external_group_accesses WHERE _uuid_id = mapping) THEN
    RAISE EXCEPTION 'Removing the mapping left an orphan shared grant';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM public.sync_jobs WHERE external_group_id = asset AND action = 'RECONCILE_ASSET') THEN
    RAISE EXCEPTION 'Mapping changes did not queue reconciliation';
  END IF;
  IF pg_catalog.has_function_privilege('anon', 'public.register_google_group(text,text,text,text)', 'EXECUTE') THEN
    RAISE EXCEPTION 'Anonymous registration should not be available';
  END IF;
END;
$$;

SET LOCAL ROLE authenticated;
DO $$
BEGIN
  BEGIN
    PERFORM public.register_google_group('example.com', 'unauthorized-smoke', 'other@example.com', 'Unauthorized');
    RAISE EXCEPTION 'Registration did not require Google editor permission';
  EXCEPTION WHEN insufficient_privilege THEN NULL;
  END;
END;
$$;
RESET ROLE;

-- Exercise the same invoker/RLS path as a non-admin Google tenant editor.
DO $$
DECLARE editor UUID := pg_catalog.gen_random_uuid(); editor_group UUID; person UUID; tenant UUID;
BEGIN
  INSERT INTO auth.users(id, email, raw_app_meta_data, raw_user_meta_data)
    VALUES (editor, 'google-smoke-' || editor::TEXT || '@example.com', '{"is_admin":false}', '{}');
  INSERT INTO public.persons(auth_user_id, email, display_name)
    VALUES (editor, 'google-smoke-' || editor::TEXT || '@example.com', 'Google smoke editor')
    ON CONFLICT (auth_user_id) DO NOTHING;
  SELECT _uuid_id INTO person FROM public.persons WHERE auth_user_id = editor;
  INSERT INTO public.groups(name, created_by) VALUES ('Google smoke editors', editor)
    RETURNING _uuid_id INTO editor_group;
  INSERT INTO public.group_members(group_id, person_id) VALUES (editor_group, person)
    ON CONFLICT (group_id, person_id) DO NOTHING;
  SELECT _uuid_id INTO tenant FROM public.tenant_assets WHERE tenant_name = 'google';
  IF tenant IS NULL THEN
    INSERT INTO public.tenant_assets(tenant_name) VALUES ('google') RETURNING _uuid_id INTO tenant;
  END IF;
  INSERT INTO public.tenant_asset_policies(tenant_asset_id, group_id, permission)
    VALUES (tenant, editor_group, 'EDITOR');
  PERFORM pg_catalog.set_config('request.jwt.claims', '{"sub":"' || editor::TEXT || '","role":"authenticated"}', TRUE);
  PERFORM pg_catalog.set_config('test.google_group_id', editor_group::TEXT, TRUE);
END;
$$;
SET LOCAL ROLE authenticated;
DO $$
DECLARE asset UUID; mapping UUID;
BEGIN
  IF public.is_admin() OR NOT public.has_tenant_permission('google', 'EDITOR') THEN
    RAISE EXCEPTION 'Google editor fixture is not a non-admin editor';
  END IF;
  asset := public.register_google_group('example.com', 'google-editor-smoke', 'editor@example.com', 'Editor target');
  mapping := public.create_google_group_membership(asset, pg_catalog.current_setting('test.google_group_id')::UUID);
  PERFORM public.delete_google_group_membership(mapping);
  IF EXISTS (SELECT 1 FROM public.google_org_memberships WHERE id = mapping) THEN
    RAISE EXCEPTION 'Google editor could not remove the provider mapping';
  END IF;
END;
$$;
RESET ROLE;
ROLLBACK;
