-- Stable pg-persistence record names owned by this module.
COMMENT ON TABLE core.audit_events IS '@graphql({"name": "AuditEvent"})';

-- Stable pg-persistence record names owned by this module.
COMMENT ON TABLE github.github_team_groups IS '@graphql({"name": "GitHubTeamGroup"})';
COMMENT ON TABLE github.github_org_groups IS '@graphql({"name": "GitHubOrgGroup"})';
COMMENT ON TABLE github.github_team_memberships IS '@graphql({"name": "GitHubTeamMembership"})';
COMMENT ON TABLE github.github_org_memberships IS '@graphql({"name": "GitHubOrgMembership"})';

-- Stable pg-persistence record names owned by this module.
COMMENT ON TABLE asana.asana_project_groups IS '@graphql({"name": "AsanaProjectGroup"})';
COMMENT ON TABLE asana.asana_project_memberships IS '@graphql({"name": "AsanaProjectMembership"})';

-- Stable pg-persistence record names owned by this module.
COMMENT ON TABLE discord.discord_org_groups IS '@graphql({"name": "DiscordOrgGroup"})';
COMMENT ON TABLE discord.discord_org_memberships IS '@graphql({"name": "DiscordOrgMembership"})';
COMMENT ON TABLE discord.discord_server_role_groups IS '@graphql({"name": "DiscordServerRoleGroup"})';
COMMENT ON TABLE discord.discord_server_role_memberships IS '@graphql({"name": "DiscordServerRoleMembership"})';

-- Stable pg-persistence record names owned by this module.
COMMENT ON TABLE google.google_org_groups IS '@graphql({"name": "GoogleOrgGroup"})';
COMMENT ON TABLE google.google_org_memberships IS '@graphql({"name": "GoogleOrgMembership"})';

-- Domain operations use invoker rights. Their statements retain caller RLS and
-- existing privileged auth helpers retain their own authorization checks.

CREATE FUNCTION core.storage_set_user_admin(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    PERFORM public.set_user_admin((input->>'target_user_id')::uuid, (input->>'is_admin')::boolean); RETURN jsonb_build_object('result', 'true'::jsonb);
END;
$function$;
COMMENT ON FUNCTION core.storage_set_user_admin(jsonb) IS '@graphql({"name": "storageSetUserAdmin"})';
REVOKE ALL ON FUNCTION core.storage_set_user_admin(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_set_user_admin(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_get_user_by_id(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', public.get_user_by_id_json((input->>'user_id')::uuid));
END;
$function$;
COMMENT ON FUNCTION core.storage_get_user_by_id(jsonb) IS '@graphql({"name": "storageGetUserById"})';
REVOKE ALL ON FUNCTION core.storage_get_user_by_id(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_get_user_by_id(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_get_all_users(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', public.get_all_users_json());
END;
$function$;
COMMENT ON FUNCTION core.storage_get_all_users(jsonb) IS '@graphql({"name": "storageGetAllUsers"})';
REVOKE ALL ON FUNCTION core.storage_get_all_users(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_get_all_users(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_search_users(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', public.search_users_json(input->>'search_query'));
END;
$function$;
COMMENT ON FUNCTION core.storage_search_users(jsonb) IS '@graphql({"name": "storageSearchUsers"})';
REVOKE ALL ON FUNCTION core.storage_search_users(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_search_users(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_delete_user(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', to_jsonb(public.delete_user_by_id((input->>'user_id')::uuid)));
END;
$function$;
COMMENT ON FUNCTION core.storage_delete_user(jsonb) IS '@graphql({"name": "storageDeleteUser"})';
REVOKE ALL ON FUNCTION core.storage_delete_user(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_delete_user(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_check_tenant_permission(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', to_jsonb(public.check_tenant_permission_for_user((input->>'p_user_id')::uuid, input->>'p_tenant', input->>'p_required_permission')));
END;
$function$;
COMMENT ON FUNCTION core.storage_check_tenant_permission(jsonb) IS '@graphql({"name": "storageCheckTenantPermission"})';
REVOKE ALL ON FUNCTION core.storage_check_tenant_permission(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_check_tenant_permission(jsonb) TO authenticated, service_role;

CREATE FUNCTION google.storage_register_group(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', to_jsonb(public.register_google_group(input->>'p_domain', input->>'p_provider_group_id', input->>'p_email', input->>'p_name')));
END;
$function$;
COMMENT ON FUNCTION google.storage_register_group(jsonb) IS '@graphql({"name": "storageRegisterGoogleGroup"})';
REVOKE ALL ON FUNCTION google.storage_register_group(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION google.storage_register_group(jsonb) TO authenticated, service_role;

CREATE FUNCTION google.storage_create_membership(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', to_jsonb(public.create_google_group_membership((input->>'p_external_group_id')::uuid, (input->>'p_group_id')::uuid)));
END;
$function$;
COMMENT ON FUNCTION google.storage_create_membership(jsonb) IS '@graphql({"name": "storageCreateGoogleMembership"})';
REVOKE ALL ON FUNCTION google.storage_create_membership(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION google.storage_create_membership(jsonb) TO authenticated, service_role;

CREATE FUNCTION google.storage_delete_membership(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
BEGIN
    RETURN jsonb_build_object('result', to_jsonb(public.delete_google_group_membership((input->>'p_membership_id')::uuid)));
END;
$function$;
COMMENT ON FUNCTION google.storage_delete_membership(jsonb) IS '@graphql({"name": "storageDeleteGoogleMembership"})';
REVOKE ALL ON FUNCTION google.storage_delete_membership(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION google.storage_delete_membership(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_claim_sync_job(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$

DECLARE claimed core.sync_jobs;
BEGIN
    UPDATE core.sync_jobs SET status = 'RUNNING', next_retry_at = NULL
    WHERE _uuid_id = (
        SELECT _uuid_id FROM core.sync_jobs
        WHERE status IN ('PENDING', 'FAILED')
          AND (next_retry_at IS NULL OR next_retry_at <= now())
          AND (input->>'group_type' IS NULL OR group_type = input->>'group_type')
        ORDER BY created_at, _uuid_id
        FOR UPDATE SKIP LOCKED LIMIT 1
    ) RETURNING * INTO claimed;
    RETURN jsonb_build_object('result', CASE WHEN claimed._uuid_id IS NULL THEN NULL ELSE to_jsonb(claimed) END);
END;
$function$;
COMMENT ON FUNCTION core.storage_claim_sync_job(jsonb) IS '@graphql({"name": "storageClaimSyncJob"})';
REVOKE ALL ON FUNCTION core.storage_claim_sync_job(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_claim_sync_job(jsonb) TO service_role;

CREATE FUNCTION core.storage_create_sync_job(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$

DECLARE result core.sync_jobs; attempt integer;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended((input->>'external_group_id') || '/' || (input->>'action'), 0));
    FOR attempt IN 1..3 LOOP
        SELECT * INTO result FROM core.sync_jobs
          WHERE external_group_id = (input->>'external_group_id')::uuid
            AND action = input->>'action' AND status IN ('PENDING', 'RUNNING')
          ORDER BY created_at DESC LIMIT 1;
        IF result._uuid_id IS NOT NULL THEN
            RETURN jsonb_build_object('result', to_jsonb(result));
        END IF;
        INSERT INTO core.sync_jobs(external_group_id, group_type, tenant_name, action)
        VALUES ((input->>'external_group_id')::uuid, input->>'group_type', input->>'tenant_name', input->>'action')
        ON CONFLICT DO NOTHING RETURNING * INTO result;
        IF result._uuid_id IS NOT NULL THEN
            RETURN jsonb_build_object('result', to_jsonb(result));
        END IF;
        -- A legacy database producer may enqueue without the advisory lock.
        -- Re-read after its unique conflict; retry if its job already completed.
    END LOOP;
    RAISE EXCEPTION 'Active sync job changed during enqueue; retry' USING ERRCODE = '40001';
END;
$function$;
COMMENT ON FUNCTION core.storage_create_sync_job(jsonb) IS '@graphql({"name": "storageCreateSyncJob"})';
REVOKE ALL ON FUNCTION core.storage_create_sync_job(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_create_sync_job(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_upsert_person(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$

DECLARE result core.persons;
BEGIN
    INSERT INTO core.persons(auth_user_id, display_name, email)
    VALUES ((input->>'auth_user_id')::uuid, input->>'display_name', input->>'email')
    ON CONFLICT (auth_user_id) DO UPDATE SET
      display_name = CASE WHEN input ? 'display_name' THEN EXCLUDED.display_name ELSE persons.display_name END,
      email = CASE WHEN input ? 'email' THEN EXCLUDED.email ELSE persons.email END
    RETURNING * INTO result;
    RETURN jsonb_build_object('result', to_jsonb(result));
END;
$function$;
COMMENT ON FUNCTION core.storage_upsert_person(jsonb) IS '@graphql({"name": "storageUpsertPerson"})';
REVOKE ALL ON FUNCTION core.storage_upsert_person(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_upsert_person(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_upsert_external_identity(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$

DECLARE result core.external_identities;
BEGIN
    INSERT INTO core.external_identities(person_id, provider, external_user_id, external_username, verified_at)
    VALUES ((input->>'person_id')::uuid, input->>'provider', input->>'external_user_id', input->>'external_username', (input->>'verified_at')::timestamptz)
    ON CONFLICT (person_id, provider) DO UPDATE SET
      external_user_id = EXCLUDED.external_user_id,
      external_username = EXCLUDED.external_username,
      verified_at = EXCLUDED.verified_at
    RETURNING * INTO result;
    RETURN jsonb_build_object('result', to_jsonb(result));
END;
$function$;
COMMENT ON FUNCTION core.storage_upsert_external_identity(jsonb) IS '@graphql({"name": "storageUpsertExternalIdentity"})';
REVOKE ALL ON FUNCTION core.storage_upsert_external_identity(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_upsert_external_identity(jsonb) TO authenticated, service_role;

CREATE FUNCTION core.storage_merge_persons(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$

BEGIN
    IF input->>'source' = input->>'target' THEN
        RAISE EXCEPTION 'Cannot merge a person into itself';
    END IF;
    -- RLS authorizes every statement. Any failure rolls the entire operation back.
    IF NOT EXISTS (SELECT 1 FROM core.persons WHERE _uuid_id = (input->>'target')::uuid) THEN
        RAISE EXCEPTION 'Target person not found';
    END IF;
    -- Membership policies permit INSERT/DELETE, not UPDATE. Move the rows using
    -- those existing permissions, preserving membership IDs and join timestamps.
    WITH moved AS (
        DELETE FROM core.group_members WHERE person_id = (input->>'source')::uuid
        RETURNING _uuid_id, group_id, joined_at
    )
    INSERT INTO core.group_members(_uuid_id, group_id, person_id, joined_at)
        SELECT _uuid_id, group_id, (input->>'target')::uuid, joined_at FROM moved;
    UPDATE core.external_identities SET person_id = (input->>'target')::uuid WHERE person_id = (input->>'source')::uuid;
    DELETE FROM core.persons WHERE _uuid_id = (input->>'source')::uuid;
    RETURN jsonb_build_object('result', 'true'::jsonb);
END;
$function$;
COMMENT ON FUNCTION core.storage_merge_persons(jsonb) IS '@graphql({"name": "storageMergePersons"})';
REVOKE ALL ON FUNCTION core.storage_merge_persons(jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION core.storage_merge_persons(jsonb) TO authenticated, service_role;

-- Polling must read only the latest row, rather than paging through an asset's history.
CREATE FUNCTION core.storage_latest_sync_job(input jsonb)
RETURNS jsonb LANGUAGE plpgsql VOLATILE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $function$
DECLARE result core.sync_jobs;
BEGIN
    SELECT * INTO result FROM core.sync_jobs
    WHERE external_group_id = (input->>'external_group_id')::uuid
    ORDER BY created_at DESC, _uuid_id DESC LIMIT 1;
    RETURN jsonb_build_object('result', CASE WHEN result._uuid_id IS NULL THEN NULL ELSE to_jsonb(result) END);
END;
$function$;
COMMENT ON FUNCTION core.storage_latest_sync_job(jsonb) IS '@graphql({"name": "storageLatestSyncJob"})';
REVOKE ALL ON FUNCTION core.storage_latest_sync_job(jsonb) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION core.storage_latest_sync_job(jsonb) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
