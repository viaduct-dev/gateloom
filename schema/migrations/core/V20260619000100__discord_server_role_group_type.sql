-- Add DISCORD_SERVER_ROLE to the allowed group_type values
ALTER TABLE public.external_groups DROP CONSTRAINT IF EXISTS external_groups_group_type_check;
ALTER TABLE public.external_groups ADD CONSTRAINT external_groups_group_type_check
    CHECK (group_type IN ('GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT', 'DISCORD_ORG', 'GOOGLE_ORG', 'DISCORD_SERVER_ROLE'));
