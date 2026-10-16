-- pg_graphql reflects current_schemas(false), including every explicitly listed
-- schema. Listing pg_catalog makes each schema load inspect thousands of built-in
-- functions and system relations, exhausting the production statement timeout
-- during concurrent requests. PostgreSQL implicitly searches pg_catalog first
-- when it is omitted; keep pg_temp explicit and last to prevent temp shadowing.
-- ALTER FUNCTION preserves SECURITY INVOKER, ownership and execution privileges.
ALTER FUNCTION public.gateloom_graphql(text, jsonb, text, jsonb)
    SET search_path = core, github, asana, discord, google, buffer, public, extensions, pg_temp;

NOTIFY pgrst, 'reload schema';
