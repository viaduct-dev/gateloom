-- Add DISCORD_SERVER_ROLE to the allowed policy_type values
ALTER TABLE public.policies DROP CONSTRAINT IF EXISTS policies_policy_type_check;
ALTER TABLE public.policies ADD CONSTRAINT policies_policy_type_check
    CHECK (policy_type IN (
        'GITHUB_TEAM', 'GITHUB_ORG', 'ASANA_PROJECT',
        'DISCORD_ORG', 'GOOGLE_ORG', 'DISCORD_SERVER_ROLE'
    ));
