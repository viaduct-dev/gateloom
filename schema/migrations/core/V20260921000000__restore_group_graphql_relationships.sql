-- Recreating the group foreign keys for ON DELETE CASCADE removed their
-- pg_graphql comments. Restore the names used by Gateloom's GraphQL queries.
-- Keep this separate from the applied migration so deployed databases upgrade.
COMMENT ON CONSTRAINT access_requests_group_id_fkey ON public.access_requests
    IS E'@graphql({"foreign_name": "group"})';
COMMENT ON CONSTRAINT tenant_asset_policies_group_id_fkey ON public.tenant_asset_policies
    IS E'@graphql({"foreign_name": "group"})';
COMMENT ON CONSTRAINT external_group_accesses_group_id_fkey ON public.external_group_accesses
    IS E'@graphql({"foreign_name": "group", "local_name": "externalAccesses"})';
