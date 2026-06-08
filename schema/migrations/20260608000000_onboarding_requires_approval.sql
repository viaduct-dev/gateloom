-- OAuth self-signups don't need admin approval — they've already proven their identity.
-- Invited users (via admin invite) do need approval since we're granting access.
ALTER TABLE public.onboarding_requests
ADD COLUMN IF NOT EXISTS requires_approval BOOLEAN NOT NULL DEFAULT true;
