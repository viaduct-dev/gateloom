-- Repair legacy groups before V20260831000100 makes created_by non-null.
--
-- V20260604000100 changed the creator FK to ON DELETE SET NULL.  That left a
-- valid production state that cannot satisfy the current GraphQL contract
-- (Group.createdBy is non-null).  Prefer a surviving member's auth identity,
-- then an existing admin, then any existing auth user.  Do not invent an auth
-- identity: a database with no usable identity must stop with an actionable
-- error instead of installing a misleading creator.

DO $$
BEGIN
    UPDATE public.groups AS group_row
       SET created_by = COALESCE(
           (
               SELECT person.auth_user_id
                 FROM public.group_members membership
                 JOIN public.persons person ON person._uuid_id = membership.person_id
                WHERE membership.group_id = group_row._uuid_id
                  AND person.auth_user_id IS NOT NULL
                ORDER BY membership.joined_at, person.id
                LIMIT 1
           ),
           (
               SELECT user_row.id
                 FROM auth.users user_row
                WHERE COALESCE(
                    (user_row.raw_app_meta_data ->> 'is_admin')::BOOLEAN,
                    FALSE
                )
                ORDER BY user_row.created_at, user_row.id
                LIMIT 1
           ),
           (
               SELECT user_row.id
                 FROM auth.users user_row
                ORDER BY user_row.created_at, user_row.id
                LIMIT 1
           )
       )
     WHERE group_row.created_by IS NULL;

    IF EXISTS (
        SELECT 1
          FROM public.groups
         WHERE created_by IS NULL
    ) THEN
        RAISE EXCEPTION
            'Cannot repair legacy groups with null created_by: no surviving auth.users identity exists';
    END IF;
END;
$$;
