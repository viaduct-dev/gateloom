-- Add DISCORD_SERVER_ROLE to the allowed policy_type values
ALTER TABLE public.external_group_accesses DROP CONSTRAINT IF EXISTS external_group_accesses_policy_type_check;
ALTER TABLE public.external_group_accesses ADD CONSTRAINT external_group_accesses_policy_type_check
    CHECK (policy_type IN (
        'GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT',
        'DISCORD_ORG', 'GOOGLE_ORG', 'DISCORD_SERVER_ROLE'
    ));
