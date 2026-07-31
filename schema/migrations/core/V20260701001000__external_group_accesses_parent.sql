-- Make the shared external access parent table match the GraphQL/PostGraphile model.

ALTER TABLE public.policies RENAME TO external_group_accesses;
-- Postgres does not rename constraints/indexes when a table is renamed — the FK constraint
-- keeps its original name (policies_group_id_fkey) unless renamed explicitly.
ALTER TABLE public.external_group_accesses RENAME CONSTRAINT policies_group_id_fkey TO external_group_accesses_group_id_fkey;

ALTER TABLE public.external_group_accesses
    ADD COLUMN IF NOT EXISTS external_group_id UUID,
    ADD COLUMN IF NOT EXISTS permission TEXT,
    ADD COLUMN IF NOT EXISTS sync_status TEXT NOT NULL DEFAULT 'PENDING';

UPDATE public.external_group_accesses ega
SET
    external_group_id = m.external_group_id,
    permission = m.permission,
    sync_status = m.sync_status
FROM public.github_team_memberships m
WHERE ega.id = m.id;

UPDATE public.external_group_accesses ega
SET
    external_group_id = m.external_group_id,
    permission = m.permission,
    sync_status = m.sync_status
FROM public.github_org_memberships m
WHERE ega.id = m.id;

UPDATE public.external_group_accesses ega
SET
    external_group_id = m.external_group_id,
    permission = m.permission,
    sync_status = m.sync_status
FROM public.asana_project_memberships m
WHERE ega.id = m.id;

UPDATE public.external_group_accesses ega
SET
    external_group_id = m.external_group_id,
    permission = m.permission,
    sync_status = m.sync_status
FROM public.discord_org_memberships m
WHERE ega.id = m.id;

UPDATE public.external_group_accesses ega
SET
    external_group_id = m.external_group_id,
    permission = m.permission,
    sync_status = m.sync_status
FROM public.discord_server_role_memberships m
WHERE ega.id = m.id;

UPDATE public.external_group_accesses ega
SET
    external_group_id = m.external_group_id,
    permission = m.permission,
    sync_status = m.sync_status
FROM public.google_org_memberships m
WHERE ega.id = m.id;

DELETE FROM public.external_group_accesses
WHERE external_group_id IS NULL
   OR permission IS NULL;

ALTER TABLE public.external_group_accesses
    ALTER COLUMN external_group_id SET NOT NULL,
    ALTER COLUMN permission SET NOT NULL;

ALTER TABLE public.external_group_accesses
    ADD CONSTRAINT external_group_accesses_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES public.external_groups(id) ON DELETE RESTRICT,
    ADD CONSTRAINT external_group_accesses_sync_status_check
    CHECK (sync_status IN ('HEALTHY', 'PENDING', 'DEGRADED', 'FAILED'));

CREATE INDEX IF NOT EXISTS idx_external_group_accesses_group_id
    ON public.external_group_accesses(group_id);

CREATE INDEX IF NOT EXISTS idx_external_group_accesses_external_group_id
    ON public.external_group_accesses(external_group_id);
