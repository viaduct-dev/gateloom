-- Add targeted CASCADE deletes for clearly owned relationships.
-- Philosophy: owned rows (memberships, identities, requests) cascade when
-- their parent is deleted. The parent entities themselves never cascade.

-- Person-owned: deleting a person removes their memberships, identities, onboarding requests
ALTER TABLE public.onboarding_requests DROP CONSTRAINT IF EXISTS onboarding_requests_person_id_fkey;
ALTER TABLE public.onboarding_requests ADD CONSTRAINT onboarding_requests_person_id_fkey
    FOREIGN KEY (person_id) REFERENCES public.persons(id) ON DELETE CASCADE;

ALTER TABLE public.external_identities DROP CONSTRAINT IF EXISTS external_identities_person_id_fkey;
ALTER TABLE public.external_identities ADD CONSTRAINT external_identities_person_id_fkey
    FOREIGN KEY (person_id) REFERENCES public.persons(id) ON DELETE CASCADE;

ALTER TABLE public.group_members DROP CONSTRAINT IF EXISTS group_members_person_id_fkey;
ALTER TABLE public.group_members ADD CONSTRAINT group_members_person_id_fkey
    FOREIGN KEY (person_id) REFERENCES public.persons(id) ON DELETE CASCADE;

-- Group-owned: deleting a group removes its memberships (not the persons)
ALTER TABLE public.group_members DROP CONSTRAINT IF EXISTS group_members_group_id_fkey;
ALTER TABLE public.group_members ADD CONSTRAINT group_members_group_id_fkey
    FOREIGN KEY (group_id) REFERENCES public.groups(id) ON DELETE CASCADE;
