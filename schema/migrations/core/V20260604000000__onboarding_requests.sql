CREATE TABLE IF NOT EXISTS public.onboarding_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    person_id UUID NOT NULL REFERENCES public.persons(id) ON DELETE CASCADE,
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    github_username TEXT,
    github_user_id TEXT,
    discord_username TEXT,
    discord_user_id TEXT,
    google_email TEXT,
    submitted_at TIMESTAMP WITH TIME ZONE,
    reviewed_by UUID REFERENCES auth.users(id) ON DELETE SET NULL,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    reviewer_note TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_onboarding_requests_person ON public.onboarding_requests(person_id);
CREATE INDEX IF NOT EXISTS idx_onboarding_requests_status ON public.onboarding_requests(status);

ALTER TABLE public.onboarding_requests ENABLE ROW LEVEL SECURITY;

-- Anyone authenticated can read/write their own request
CREATE POLICY "onboarding_requests_own" ON public.onboarding_requests
    FOR ALL USING (
        person_id IN (
            SELECT id FROM public.persons WHERE auth_user_id = auth.uid()
        )
    );

-- Admins can read all and update status
CREATE POLICY "onboarding_requests_admin_read" ON public.onboarding_requests
    FOR SELECT USING (
        EXISTS (SELECT 1 FROM auth.users WHERE id = auth.uid() AND raw_app_meta_data->>'is_admin' = 'true')
    );

CREATE POLICY "onboarding_requests_admin_update" ON public.onboarding_requests
    FOR UPDATE USING (
        EXISTS (SELECT 1 FROM auth.users WHERE id = auth.uid() AND raw_app_meta_data->>'is_admin' = 'true')
    );
