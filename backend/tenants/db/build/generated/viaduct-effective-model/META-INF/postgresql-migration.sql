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
