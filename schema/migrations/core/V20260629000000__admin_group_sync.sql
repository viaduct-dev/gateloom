-- Sync group membership to Supabase auth admin status.
-- Being a member of the group named "Admins" is synonymous with isAdmin.
-- This trigger fires on insert/delete of group_members rows and calls
-- set_user_admin() to keep app_metadata.is_admin in sync automatically.
--
-- group_members.person_id references persons.id, which has auth_user_id.

CREATE OR REPLACE FUNCTION public.sync_admin_group_membership()
RETURNS TRIGGER AS $$
DECLARE
    group_name TEXT;
    auth_user_id UUID;
    person_id UUID;
BEGIN
    IF TG_OP = 'INSERT' THEN
        SELECT name INTO group_name FROM public.groups WHERE id = NEW.group_id;
        person_id := NEW.person_id;
    ELSE
        SELECT name INTO group_name FROM public.groups WHERE id = OLD.group_id;
        person_id := OLD.person_id;
    END IF;

    IF group_name = 'Admins' THEN
        SELECT p.auth_user_id INTO auth_user_id
        FROM public.persons p
        WHERE p.id = person_id;

        IF auth_user_id IS NOT NULL THEN
            UPDATE auth.users
            SET raw_app_meta_data =
                COALESCE(raw_app_meta_data, '{}'::jsonb) ||
                jsonb_build_object('is_admin', TG_OP = 'INSERT')
            WHERE id = auth_user_id;
        END IF;
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, auth;

CREATE TRIGGER sync_admin_group_membership_trigger
AFTER INSERT OR DELETE ON public.group_members
FOR EACH ROW EXECUTE FUNCTION public.sync_admin_group_membership();

-- Backfill: set is_admin=true for any users already in the Admins group
UPDATE auth.users u
SET raw_app_meta_data =
    COALESCE(raw_app_meta_data, '{}'::jsonb) ||
    jsonb_build_object('is_admin', true)
FROM public.group_members gm
JOIN public.groups g ON g.id = gm.group_id
JOIN public.persons p ON p.id = gm.person_id
WHERE g.name = 'Admins'
  AND u.id = p.auth_user_id;
