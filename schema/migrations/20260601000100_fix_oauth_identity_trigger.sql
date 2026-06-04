-- Fix the OAuth identity sync trigger to use person_id instead of user_id,
-- joining through persons.auth_user_id to find the matching person record.
-- The old trigger was broken because it referenced a non-existent "user_id" column.

CREATE OR REPLACE FUNCTION public.sync_oauth_identity_to_external()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_provider TEXT;
    v_external_user_id TEXT;
    v_external_username TEXT;
    v_person_id UUID;
BEGIN
    v_provider := NEW.provider;

    -- Only handle github for now (google identity doesn't imply a GitHub/Asana identity)
    IF v_provider NOT IN ('github') THEN
        RETURN NEW;
    END IF;

    -- Find the ViaAccess person for this auth user
    SELECT id INTO v_person_id
    FROM public.persons
    WHERE auth_user_id = NEW.user_id::uuid
    LIMIT 1;

    -- No person record yet — skip. The person will be linked when created via People page.
    IF v_person_id IS NULL THEN
        RETURN NEW;
    END IF;

    -- Extract the stable provider user id from identity_data
    v_external_user_id := COALESCE(
        NEW.identity_data->>'sub',
        NEW.identity_data->>'provider_id'
    );

    -- Extract username/handle
    v_external_username := COALESCE(
        NEW.identity_data->>'user_name',
        NEW.identity_data->>'login',
        NEW.identity_data->>'preferred_username',
        NEW.identity_data->>'email'
    );

    IF v_external_user_id IS NULL OR v_external_username IS NULL THEN
        RETURN NEW;
    END IF;

    INSERT INTO public.external_identities (
        person_id,
        provider,
        external_user_id,
        external_username,
        verified_at
    )
    VALUES (
        v_person_id,
        v_provider,
        v_external_user_id,
        v_external_username,
        now()
    )
    ON CONFLICT (person_id, provider) DO UPDATE SET
        external_user_id  = EXCLUDED.external_user_id,
        external_username = EXCLUDED.external_username,
        verified_at       = EXCLUDED.verified_at;

    RETURN NEW;
END;
$$;
