-- Fix: groups should not be deleted when their creator's auth user is deleted.
-- Previously ON DELETE CASCADE caused production groups to be wiped when test
-- auth users were cleaned up.
ALTER TABLE public.groups DROP CONSTRAINT IF EXISTS groups_owner_id_fkey;
ALTER TABLE public.groups ADD CONSTRAINT groups_owner_id_fkey
    FOREIGN KEY (created_by) REFERENCES auth.users(id) ON DELETE SET NULL;
