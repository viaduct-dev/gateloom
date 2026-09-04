ALTER TABLE "public"."access_requests" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."discord_server_role_groups" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."external_groups" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."external_group_accesses" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."external_identities" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."groups" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."group_members" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."import_requests" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."onboarding_requests" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."persons" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."sync_jobs" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."tenant_assets" ENABLE ROW LEVEL SECURITY;
ALTER TABLE "public"."tenant_asset_policies" ENABLE ROW LEVEL SECURITY;
COMMENT ON SCHEMA "public" IS E'@graphql({"inflect_names": true})';
COMMENT ON TABLE "public"."access_requests" IS E'@graphql({"name": "AccessRequest"})';
COMMENT ON TABLE "public"."discord_server_role_groups" IS E'@graphql({"name": "DiscordServerRoleGroup"})';
COMMENT ON TABLE "public"."external_groups" IS E'@graphql({"name": "ExternalGroup"})';
COMMENT ON TABLE "public"."external_group_accesses" IS E'@graphql({"name": "ExternalGroupAccess"})';
COMMENT ON TABLE "public"."external_identities" IS E'@graphql({"name": "ExternalIdentity"})';
COMMENT ON TABLE "public"."groups" IS E'@graphql({"name": "Group"})';
COMMENT ON TABLE "public"."group_members" IS E'@graphql({"name": "GroupMember"})';
COMMENT ON TABLE "public"."import_requests" IS E'@graphql({"name": "ImportRequest"})';
COMMENT ON TABLE "public"."onboarding_requests" IS E'@graphql({"name": "OnboardingRequest"})';
COMMENT ON TABLE "public"."persons" IS E'@graphql({"name": "Person"})';
COMMENT ON TABLE "public"."sync_jobs" IS E'@graphql({"name": "SyncJob"})';
COMMENT ON TABLE "public"."tenant_assets" IS E'@graphql({"name": "TenantAsset"})';
COMMENT ON TABLE "public"."tenant_asset_policies" IS E'@graphql({"name": "TenantAssetPolicy"})';
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.access_requests'::regclass
     AND column_def.attname = 'external_group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.access_requests.external_group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."access_requests" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "externalGroup"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.access_requests'::regclass
     AND column_def.attname = 'group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.access_requests.group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."access_requests" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "group"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.discord_server_role_groups'::regclass
     AND column_def.attname = 'external_group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.discord_server_role_groups.external_group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."discord_server_role_groups" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "externalGroup", "local_name": "discordServerRoleGroupsByExternalGroup"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.discord_server_role_groups'::regclass
     AND column_def.attname = 'server_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.discord_server_role_groups.server_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."discord_server_role_groups" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "server", "local_name": "discordServerRoleGroupsByServer"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.external_group_accesses'::regclass
     AND column_def.attname = 'external_group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.external_group_accesses.external_group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."external_group_accesses" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "externalGroup"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.external_group_accesses'::regclass
     AND column_def.attname = 'group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.external_group_accesses.group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."external_group_accesses" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "group", "local_name": "externalAccesses"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.external_identities'::regclass
     AND column_def.attname = 'person_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.external_identities.person_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."external_identities" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "person"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.group_members'::regclass
     AND column_def.attname = 'group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.group_members.group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."group_members" IS %L',
    constraint_name,
    '@graphql({"local_name": "members"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.group_members'::regclass
     AND column_def.attname = 'person_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.group_members.person_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."group_members" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "person"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.import_requests'::regclass
     AND column_def.attname = 'result_group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.import_requests.result_group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."import_requests" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "resultGroup"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.onboarding_requests'::regclass
     AND column_def.attname = 'person_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.onboarding_requests.person_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."onboarding_requests" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "person"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.sync_jobs'::regclass
     AND column_def.attname = 'external_group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.sync_jobs.external_group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."sync_jobs" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "externalGroup"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.tenant_asset_policies'::regclass
     AND column_def.attname = 'tenant_asset_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.tenant_asset_policies.tenant_asset_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."tenant_asset_policies" IS %L',
    constraint_name,
    '@graphql({"local_name": "policies", "foreign_name": "tenantAsset"})'
  );
END
$pg_graphql$;
DO $pg_graphql$
DECLARE
  constraint_name text;
BEGIN
  SELECT constraint_def.conname
    INTO constraint_name
    FROM pg_constraint constraint_def
    JOIN pg_attribute column_def
      ON column_def.attrelid = constraint_def.conrelid
     AND column_def.attnum = ANY (constraint_def.conkey)
   WHERE constraint_def.contype = 'f'
     AND constraint_def.conrelid =
         'public.tenant_asset_policies'::regclass
     AND column_def.attname = 'group_id'
   LIMIT 1;
  IF constraint_name IS NULL THEN
    RAISE EXCEPTION 'No foreign key found for public.tenant_asset_policies.group_id';
  END IF;
  EXECUTE format(
    'COMMENT ON CONSTRAINT %I ON "public"."tenant_asset_policies" IS %L',
    constraint_name,
    '@graphql({"foreign_name": "group"})'
  );
END
$pg_graphql$;
