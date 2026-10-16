-- Recreating these foreign keys to change their delete actions removed the
-- pg_graphql comments from V20260807000200. Restore the modeled field names.
COMMENT ON CONSTRAINT external_group_accesses_group_id_fkey ON public.external_group_accesses
    IS '@graphql({"foreign_name": "group", "local_name": "externalAccesses"})';

COMMENT ON CONSTRAINT access_requests_group_id_fkey ON public.access_requests
    IS '@graphql({"foreign_name": "group"})';

COMMENT ON CONSTRAINT tenant_asset_policies_group_id_fkey ON public.tenant_asset_policies
    IS '@graphql({"foreign_name": "group"})';

NOTIFY pgrst, 'reload schema';
