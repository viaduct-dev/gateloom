-- Migration: rename "asset" concept to "external_group" throughout the ViaAccess schema.
-- Also:
--   - Drops github_repo_assets, github_repo_policies (GitHub Repo support removed)
--   - Drops asana_portfolio_assets, asana_portfolio_policies (Asana Portfolio support removed)
--   - Adds github_org_groups table (new GitHub Org support)
--   - Renames asset_type → group_type, asset_id → external_group_id everywhere
--   - Updates CHECK constraints to remove GITHUB_REPO / ASANA_PORTFOLIO values

-- ============================================================
-- 1. Rename the core "assets" table to "external_groups"
-- ============================================================

ALTER TABLE assets RENAME TO external_groups;

-- Rename the asset_type column to group_type
ALTER TABLE external_groups RENAME COLUMN asset_type TO group_type;

-- Update the CHECK constraint on group_type to drop removed values
ALTER TABLE external_groups DROP CONSTRAINT IF EXISTS assets_asset_type_check;
ALTER TABLE external_groups ADD CONSTRAINT external_groups_group_type_check
    CHECK (group_type IN ('GITHUB_TEAM', 'ASANA_PROJECT', 'GITHUB_ORG'));

-- ============================================================
-- 2. Drop removed sub-tables and policy tables
-- ============================================================

-- Drop GitHub repo tables
DROP TABLE IF EXISTS github_repo_policies;
DROP TABLE IF EXISTS github_repo_assets;

-- Drop Asana portfolio tables
DROP TABLE IF EXISTS asana_portfolio_policies;
DROP TABLE IF EXISTS asana_portfolio_assets;

-- ============================================================
-- 3. Rename remaining sub-tables
-- ============================================================

ALTER TABLE github_team_assets RENAME TO github_team_groups;
ALTER TABLE asana_project_assets RENAME TO asana_project_groups;

-- ============================================================
-- 4. Rename policy tables to membership tables
-- ============================================================

ALTER TABLE github_team_policies RENAME TO github_team_memberships;
ALTER TABLE asana_project_policies RENAME TO asana_project_memberships;

-- Rename asset_id → external_group_id in membership tables
ALTER TABLE github_team_memberships RENAME COLUMN asset_id TO external_group_id;
ALTER TABLE asana_project_memberships RENAME COLUMN asset_id TO external_group_id;

-- Update the FK constraint names to match new naming (drop old, add new)
ALTER TABLE github_team_memberships
    DROP CONSTRAINT IF EXISTS github_team_policies_asset_id_fkey;
ALTER TABLE github_team_memberships
    ADD CONSTRAINT github_team_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES external_groups(id) ON DELETE CASCADE;

ALTER TABLE asana_project_memberships
    DROP CONSTRAINT IF EXISTS asana_project_policies_asset_id_fkey;
ALTER TABLE asana_project_memberships
    ADD CONSTRAINT asana_project_memberships_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES external_groups(id) ON DELETE CASCADE;

-- ============================================================
-- 5. Update access_requests: rename asset_id → external_group_id
-- ============================================================

ALTER TABLE access_requests RENAME COLUMN asset_id TO external_group_id;

ALTER TABLE access_requests
    DROP CONSTRAINT IF EXISTS access_requests_asset_id_fkey;
ALTER TABLE access_requests
    ADD CONSTRAINT access_requests_external_group_id_fkey
    FOREIGN KEY (external_group_id) REFERENCES external_groups(id) ON DELETE CASCADE;

-- ============================================================
-- 6. Update sync_jobs: rename asset_id → external_group_id, asset_type → group_type
-- ============================================================

ALTER TABLE sync_jobs RENAME COLUMN asset_id TO external_group_id;
ALTER TABLE sync_jobs RENAME COLUMN asset_type TO group_type;

-- Update the FK if it exists
ALTER TABLE sync_jobs
    DROP CONSTRAINT IF EXISTS sync_jobs_asset_id_fkey;

-- ============================================================
-- 7. Update shared external group access CHECK constraint
-- ============================================================

ALTER TABLE external_group_accesses DROP CONSTRAINT IF EXISTS external_group_accesses_policy_type_check;
ALTER TABLE external_group_accesses ADD CONSTRAINT external_group_accesses_policy_type_check
    CHECK (policy_type IN ('GITHUB_TEAM', 'ASANA_PROJECT'));

-- ============================================================
-- 8. Add new github_org_groups table
-- ============================================================

CREATE TABLE IF NOT EXISTS github_org_groups (
    id UUID PRIMARY KEY REFERENCES external_groups(id) ON DELETE CASCADE,
    org TEXT NOT NULL
);

-- ============================================================
-- 9. Drop and re-create any views/functions that reference old names
--    (update the check_tenant_permission_for_user function if it references assets)
-- ============================================================

-- Update any indexes that may reference old table/column names
-- (PostgREST will use the new names automatically after rename)

-- Rename index on external_groups if asset_type index exists
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'idx_assets_asset_type') THEN
        ALTER INDEX idx_assets_asset_type RENAME TO idx_external_groups_group_type;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'idx_assets_tenant_name') THEN
        ALTER INDEX idx_assets_tenant_name RENAME TO idx_external_groups_tenant_name;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'idx_sync_jobs_asset_id') THEN
        ALTER INDEX idx_sync_jobs_asset_id RENAME TO idx_sync_jobs_external_group_id;
    END IF;
END $$;

-- ============================================================
-- 10. Update RLS policies to reference new table/column names
-- ============================================================

-- Drop and re-enable RLS on renamed tables
-- (Postgres preserves RLS policies through RENAME, but policy conditions
--  that reference column names by string may need updating)

-- Refresh any policy that referenced "asset_id" on access_requests
-- (RLS policies are expression-based and get their column refs from the new schema)
-- No action needed — Postgres updates internal references on rename.

-- Re-create the unique partial index on sync_jobs if it referenced asset_id
DO $$
BEGIN
    -- Drop the old unique index if it exists with old column name
    IF EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = 'sync_jobs_active_reconcile_unique') THEN
        DROP INDEX sync_jobs_active_reconcile_unique;
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS sync_jobs_active_reconcile_unique
    ON sync_jobs (external_group_id, action)
    WHERE status IN ('PENDING', 'RUNNING');
