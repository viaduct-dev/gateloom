-- Policies that referenced auth.users directly broke in production because
-- the authenticated role lacks SELECT on auth.users. Replace with is_admin()
-- which uses auth.jwt() and works in all environments.

DO $$ BEGIN

DROP POLICY IF EXISTS onboarding_requests_admin_read ON onboarding_requests;
DROP POLICY IF EXISTS onboarding_requests_admin_update ON onboarding_requests;

CREATE POLICY onboarding_requests_admin_read ON onboarding_requests
  FOR SELECT USING (is_admin());

CREATE POLICY onboarding_requests_admin_update ON onboarding_requests
  FOR UPDATE USING (is_admin());

END $$;
