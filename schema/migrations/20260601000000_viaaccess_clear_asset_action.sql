-- Add CLEAR_ASSET action to sync_jobs
ALTER TABLE public.sync_jobs
    DROP CONSTRAINT IF EXISTS sync_jobs_action_check;
ALTER TABLE public.sync_jobs
    ADD CONSTRAINT sync_jobs_action_check
    CHECK (action IN ('RECONCILE_ASSET', 'PREVIEW_ASSET', 'IMPORT_ASSET', 'CLEAR_ASSET'));
