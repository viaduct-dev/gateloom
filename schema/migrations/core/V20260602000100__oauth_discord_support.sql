CREATE OR REPLACE FUNCTION public.sync_oauth_identity_to_external()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
SET row_security = off
AS $func$
DECLARE
    v_provider TEXT;
    v_external_user_id TEXT;
    v_external_username TEXT;
    v_person_id UUID;
    v_new_blank_person_id UUID;
BEGIN
    v_provider := NEW.provider;

    IF v_provider NOT IN ('github', 'discord') THEN
        RETURN NEW;
    END IF;

    v_external_user_id := COALESCE(
        NEW.identity_data->>'sub',
        NEW.identity_data->>'provider_id'
    );

    IF v_provider = 'github' THEN
        v_external_username := COALESCE(
            NEW.identity_data->>'user_name',
            NEW.identity_data->>'login',
            NEW.identity_data->>'preferred_username',
            NEW.identity_data->>'email'
        );
    ELSIF v_provider = 'discord' THEN
        v_external_username := COALESCE(
            (NEW.identity_data->'custom_claims')->>'global_name',
            NEW.identity_data->>'name',
            NEW.identity_data->>'full_name',
            NEW.identity_data->>'email'
        );
    END IF;

    IF v_external_user_id IS NULL OR v_external_username IS NULL THEN
        RETURN NEW;
    END IF;

    -- Find the blank person auto-created by create_person_for_new_user
    SELECT id INTO v_new_blank_person_id
    FROM public.persons
    WHERE auth_user_id = NEW.user_id::uuid
    LIMIT 1;

    -- Find a pre-existing person by external identity (excluding the blank one)
    SELECT ei.person_id INTO v_person_id
    FROM public.external_identities ei
    WHERE ei.provider = v_provider
      AND ei.external_user_id = v_external_user_id
      AND (v_new_blank_person_id IS NULL OR ei.person_id != v_new_blank_person_id)
    LIMIT 1;

    IF v_person_id IS NOT NULL AND v_new_blank_person_id IS NOT NULL AND v_person_id != v_new_blank_person_id THEN
        -- Merge: clear auth_user_id from blank person first (removes unique conflict)
        UPDATE public.persons SET auth_user_id = NULL WHERE id = v_new_blank_person_id;
        -- Link pre-existing person to this auth user
        UPDATE public.persons SET auth_user_id = NEW.user_id::uuid WHERE id = v_person_id;
        -- Re-parent any group memberships
        UPDATE public.group_members SET person_id = v_person_id WHERE person_id = v_new_blank_person_id;
        -- Delete the blank duplicate
        DELETE FROM public.persons WHERE id = v_new_blank_person_id;

    ELSIF v_person_id IS NULL THEN
        v_person_id := v_new_blank_person_id;
    END IF;

    IF v_person_id IS NULL THEN
        RETURN NEW;
    END IF;

    INSERT INTO public.external_identities (
        person_id, provider, external_user_id, external_username, verified_at
    )
    VALUES (v_person_id, v_provider, v_external_user_id, v_external_username, now())
    ON CONFLICT (provider, external_user_id) DO UPDATE SET
        person_id         = EXCLUDED.person_id,
        external_username = EXCLUDED.external_username,
        verified_at       = EXCLUDED.verified_at;

    RETURN NEW;
END;
$func$;
