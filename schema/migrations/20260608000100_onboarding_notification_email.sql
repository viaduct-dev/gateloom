-- Separate notification email for onboarding approval.
-- The google_email field is for Google Workspace identity; this is where we send
-- the "your account has been approved" notification.
ALTER TABLE public.onboarding_requests
ADD COLUMN IF NOT EXISTS notification_email TEXT;
