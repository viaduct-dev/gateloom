-- pg_graphql cannot expose anonymous TABLE return types. JSON wrappers keep the existing
-- authorization checks while allowing Gateloom to use the pg_graphql transport.
CREATE OR REPLACE FUNCTION public.get_all_users_json()
RETURNS JSONB
LANGUAGE sql
SECURITY INVOKER
STABLE
AS $$
    SELECT COALESCE(jsonb_agg(to_jsonb(result)), '[]'::jsonb)
    FROM public.get_all_users() AS result
$$;

CREATE OR REPLACE FUNCTION public.search_users_json(search_query TEXT)
RETURNS JSONB
LANGUAGE sql
SECURITY INVOKER
STABLE
AS $$
    SELECT COALESCE(jsonb_agg(to_jsonb(result)), '[]'::jsonb)
    FROM public.search_users(search_query) AS result
$$;

CREATE OR REPLACE FUNCTION public.get_user_by_id_json(user_id UUID)
RETURNS JSONB
LANGUAGE sql
SECURITY INVOKER
STABLE
AS $$
    SELECT COALESCE(jsonb_agg(to_jsonb(result)), '[]'::jsonb)
    FROM public.get_all_users() AS result
    WHERE result.id = user_id
$$;

REVOKE ALL ON FUNCTION public.get_all_users_json() FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.search_users_json(TEXT) FROM PUBLIC, anon;
REVOKE ALL ON FUNCTION public.get_user_by_id_json(UUID) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION public.get_all_users_json() TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.search_users_json(TEXT) TO authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.get_user_by_id_json(UUID) TO authenticated, service_role;
