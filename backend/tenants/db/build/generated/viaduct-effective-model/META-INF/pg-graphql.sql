
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'access_requests'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."access_requests"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'access_requests'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."access_requests"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('416363657373526571756573743a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'discord_server_role_groups'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."discord_server_role_groups"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'discord_server_role_groups'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."discord_server_role_groups"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('446973636f7264536572766572526f6c6547726f75703a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'external_groups'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."external_groups"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'external_groups'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."external_groups"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('45787465726e616c47726f75703a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'external_group_accesses'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."external_group_accesses"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'external_group_accesses'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."external_group_accesses"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('45787465726e616c47726f75704163636573733a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'external_identities'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."external_identities"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'external_identities'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."external_identities"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('45787465726e616c4964656e746974793a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'groups'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."groups"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'groups'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."groups"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('47726f75703a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'group_members'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."group_members"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'group_members'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."group_members"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('47726f75704d656d6265723a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'import_requests'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."import_requests"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'import_requests'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."import_requests"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('496d706f7274526571756573743a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'onboarding_requests'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."onboarding_requests"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'onboarding_requests'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."onboarding_requests"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('4f6e626f617264696e67526571756573743a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'persons'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."persons"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'persons'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."persons"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('506572736f6e3a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'sync_jobs'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."sync_jobs"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'sync_jobs'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."sync_jobs"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('53796e634a6f623a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'tenant_assets'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."tenant_assets"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'tenant_assets'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."tenant_assets"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('54656e616e7441737365743a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
            DO $viaduct_global_id$
            BEGIN
              IF EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'tenant_asset_policies'
                   AND column_name = 'id'
                   AND is_generated = 'NEVER'
              ) THEN
                ALTER TABLE "public"."tenant_asset_policies"
                  DROP COLUMN "id";
              END IF;
              IF NOT EXISTS (
                SELECT 1
                  FROM information_schema.columns
                 WHERE table_schema = 'public'
                   AND table_name = 'tenant_asset_policies'
                   AND column_name = 'id'
              ) THEN
                ALTER TABLE "public"."tenant_asset_policies"
                  ADD COLUMN "id" TEXT GENERATED ALWAYS AS (
                    replace(
                      encode(
                        decode('54656e616e744173736574506f6c6963793a' || replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(translate(
  "_uuid_id"::text,
  '0123456789abcdef-',
  'GHIJKLMNOPQRSTUVW'
), 'G', '30'), 'H', '31'), 'I', '32'), 'J', '33'), 'K', '34'), 'L', '35'), 'M', '36'), 'N', '37'), 'O', '38'), 'P', '39'), 'Q', '61'), 'R', '62'), 'S', '63'), 'T', '64'), 'U', '65'), 'V', '66'), 'W', '2d'), 'hex'),
                        'base64'
                      ),
                      chr(10),
                      ''
                    )
                  ) STORED NOT NULL;
              END IF;
            END
            $viaduct_global_id$;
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
